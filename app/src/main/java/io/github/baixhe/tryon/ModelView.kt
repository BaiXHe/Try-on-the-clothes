package io.github.baixhe.tryon

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.*
import com.google.android.filament.*
import com.google.android.filament.gltfio.*
import java.util.concurrent.Executors
import kotlin.math.*

import android.os.Bundle


internal class ModelView(ctx:Context,val dark:Boolean,private val tape:TapeOverlay,
    private val angleChanged:(Int)->Unit, private val status:(Boolean)->Unit
):TextureView(ctx),TextureView.SurfaceTextureListener {
    var selected=0
        private set
    private fun select(i:Int){
        if(selected==i)return
        selected=i
        angleChanged(i)
    }
    private val taps=GestureDetector(ctx,object:GestureDetector.SimpleOnGestureListener(){
        override fun onDown(e:MotionEvent)=true
        override fun onDoubleTap(e:MotionEvent):Boolean{showAngle(0);return true}
    })
    private var scene3d:ViewerStage?=null
    private var turn=0.0
    private var zoom=1.0
    private var center=.5
    private var last=0f
    private var lastY=0f
    private var pinchY=0.0
    private val aspect get()=width.coerceAtLeast(1).toDouble()/height.coerceAtLeast(1)
    private val scale=ScaleGestureDetector(ctx,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScaleBegin(d:ScaleGestureDetector):Boolean{
            pinchY=d.focusY.toDouble()/height.coerceAtLeast(1)
            return true
        }
        override fun onScale(d:ScaleGestureDetector):Boolean {
            select(-1)
            val next=(zoom*d.scaleFactor).coerceIn(1.0,6.0)
            val here=d.focusY.toDouble()/height.coerceAtLeast(1)
            center=StudioFrame.drag(aspect,zoom,center,next,pinchY,here-pinchY)
            pinchY=here
            zoom=next
            drawFrame()
            return true
        }
    })
    private var generation=0
    private var ready=false
    var active=false
        set(value){field=value;drawFrame()}
    private val epoch=System.nanoTime()
    private var worker=Executors.newSingleThreadExecutor()
    init {
        surfaceTextureListener=this
        contentDescription="3D 男模，左右拖动旋转，双指缩放，双击恢复正面"
    }
    fun save(state:Bundle){
        state.putDouble("a",turn);state.putDouble("z",zoom)
        state.putDouble("c",center);state.putInt("i",selected)
    }
    fun restore(state:Bundle?){
        if(state==null)return
        turn=state.getDouble("a",0.0); zoom=state.getDouble("z",1.0)
        center=state.getDouble("c",.5); selected=state.getInt("i",0)
    }
    fun showAngle(i:Int){
        select(i)
        turn=Math.toRadians(if(i==3)0.0 else i*90.0)
        zoom=if(i==3)2.0 else 1.0
        center=if(i==3).65 else .5
        drawFrame()
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        taps.onTouchEvent(e)
        scale.onTouchEvent(e)
        if(e.actionMasked==MotionEvent.ACTION_MOVE && e.pointerCount==1 && !scale.isInProgress){
            select(-1)
            turn-=(e.x-last)*4/width.coerceAtLeast(1)
            if(zoom>1.0)center=StudioFrame.drag(aspect,zoom,center,zoom,.5,(e.y-lastY).toDouble()/height.coerceAtLeast(1))
            drawFrame()
        }
        val i=if(e.actionMasked==MotionEvent.ACTION_POINTER_UP && e.actionIndex==0)1 else 0
        last=e.getX(i)
        lastY=e.getY(i)
        return true
    }
    private val refresh=Runnable { drawFrame() }
    private fun drawFrame(){
        removeCallbacks(refresh)
        val s=scene3d ?: return
        if(!ready || !active || width<=0 || height<=0 || !isShown)return
        val live=s.animated && shown==null && request.key==null && android.animation.ValueAnimator.areAnimatorsEnabled()
        val seconds=(System.nanoTime()-epoch)*1e-9
        val guide=shown?.takeIf{it.key==request.key}
        if(!s.frame(width,height,turn,zoom,center,seconds,live,guide)){
            postOnAnimation(refresh)
            return
        }
        if(guide!=null){
            val frame=checkNotNull(s.framing)
            tape.show(guide,Projection(width,height,frame,turn))
        }else tape.show(null)
        if(live)postDelayed(refresh,41L)
    }
    private data class Request(val values:Map<String,Double>,val key:String?,val saved:Map<String,Double>)
    private var request=Request(preset(),null,preset())
    private var shown:TapeGuide?=null
    private var engine:TapeEngine?=null
    private var raw:ByteArray?=null
    private var loading=false
    private val rebuild=Runnable { load() }
    fun display(next:Map<String,Double>,key:String?=null,saved:Map<String,Double> = next){
        val now=Request(next,key,saved)
        if(now==request)return
        val switch=key!=request.key
        request=now
        if(switch){
            tape.show(null)
            if(key!=null)showAngle(if(TapeGuide.side(key))1 else 0)
        }
        // One job in flight and at most one newer request. Continuous sliding
        // must show intermediate results instead of starving the renderer.
        removeCallbacks(rebuild)
        if(scene3d!=null && !loading)post(rebuild)
    }
    private fun load(){
        if(loading || scene3d==null)return
        loading=true
        val token=generation
        val snapshot=request
        val currentEngine=engine
        val assets=context.assets
        worker.execute {
            val loaded=runCatching {
                val template=raw ?: assets.open("form.mhb").use { it.readBytes() }.also { raw=it }
                val bytes=BodyModel.deform(template,snapshot.values)
                val tools=currentEngine ?: TapeEngine(template)
                val guide=snapshot.key?.let{ tools.apply(bytes,snapshot.values,snapshot.saved,it) }
                Triple(bytes,guide,tools)
            }
            post {
                if(generation!=token)return@post
                loading=false
                val scene=scene3d ?: return@post
                if(snapshot.key!=request.key || snapshot.saved!=request.saved){
                    removeCallbacks(rebuild)
                    load()
                    return@post
                }
                runCatching {
                    val (bytes,guide,tools)=loaded.getOrThrow()
                    scene.replace(bytes,snapshot.values.getValue("height")/100,checkNotNull(raw))
                    engine=tools
                    shown=guide
                    ready=true
                    drawFrame()
                }.onSuccess {status(true)}.onFailure {
                    ready=false
                    android.util.Log.e("Viewer","Model loading",it)
                    tape.show(null)
                    status(false)
                }
                if(snapshot!=request)load()
            }
        }
    }
    override fun onSurfaceTextureAvailable(t:SurfaceTexture,w:Int,h:Int){
        if(worker.isShutdown)worker=Executors.newSingleThreadExecutor()
        generation++
        try {
            val manager=context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val version=manager.deviceConfigurationInfo.reqGlEsVersion
            scene3d=if(version<=0x30000 || android.os.Build.HARDWARE in listOf("ranchu","goldfish")){
                CompactStage(Surface(t),dark)
            }else{
                Gltfio.init()
                Stage(Surface(t),dark)
            }
        } catch(e:Throwable){
            android.util.Log.e("Viewer","Renderer initialization",e)
            status(false);return
        }
        load()
    }
    override fun onSurfaceTextureSizeChanged(t:SurfaceTexture,w:Int,h:Int){drawFrame()}
    override fun onSurfaceTextureUpdated(t:SurfaceTexture){}
    override fun onSurfaceTextureDestroyed(t:SurfaceTexture):Boolean {
        generation++;ready=false;loading=false;removeCallbacks(refresh);removeCallbacks(rebuild)
        tape.show(null);shown=null;engine=null
        worker.shutdownNow();scene3d?.close();scene3d=null
        return true
    }
}
