package io.github.baixhe.tryon

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import javax.microedition.khronos.opengles.GL10.*
import kotlin.math.*

class Preview(ctx:Context):GLSurfaceView(ctx),GLSurfaceView.Renderer {
    private var torso:Torso?=null
    private var arms=emptyList<Torso>()
    private var drape:Draping?=null
    private var textileId=0
    private var boundPattern:android.graphics.Bitmap?=null
    fun wear(fabric:Fabric?,ease:Double,pattern:android.graphics.Bitmap?,cut:Cut=Cut.VEST) {
        queueEvent {
            drape=fabric?.let { Draping(it,ease,pattern,cut) }
            torso?.let { drape?.reset(it,arms) }
        }
        requestRender()
    }
    fun wind() {
        queueEvent { drape?.gust() }
        requestRender()
    }
    private fun renderCloth(g:GL10) {
        val garment=drape
        val pattern=garment?.pattern
        if(pattern==null && textileId!=0) {
            g.glDeleteTextures(1,intArrayOf(textileId),0)
            textileId=0
            boundPattern=null
        }
        if(garment==null) return
        if(pattern!=null && textileId==0) {
            val ids=IntArray(1)
            g.glGenTextures(1,ids,0)
            textileId=ids[0]
        }
        if(garment.draw(g,textileId,boundPattern!==pattern)) postOnAnimation { requestRender() }
        boundPattern=pattern
    }
    private var layer:FaceLayer?=null
    private var uploaded:android.graphics.Bitmap?=null
    private var skinId=0
    private var texture=0
    private var screenWidth=0
    private var screenHeight=0
    private var pending:((android.graphics.Bitmap?)->Unit)?=null
    fun capture(done:(android.graphics.Bitmap?)->Unit) {
        pose(0f)
        queueEvent { pending=done }
        requestRender()
    }
    private fun readFrame(g:GL10):android.graphics.Bitmap {
        val w=screenWidth
        val h=screenHeight
        val data=ByteBuffer.allocateDirect(w*h*4).order(ByteOrder.nativeOrder())
        // GL errors persist across frames. Check readback separately.
        val previous=g.glGetError()
        if(previous!=GL_NO_ERROR) android.util.Log.w("TryCheck","Prior GL error $previous")
        g.glReadPixels(0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,data)
        val error=g.glGetError()
        check(error==GL_NO_ERROR) { "Readback GL error $error" }
        data.rewind()
        val pixels=IntArray(w*h)
        val rgba=data.asIntBuffer()
        for(y in 0 until h) for(x in 0 until w) {
            val v=rgba.get(y*w+x)
            pixels[(h-1-y)*w+x]=0xff000000.toInt() or ((v and 255) shl 16) or
                (v and 0xff00) or ((v ushr 16) and 255)
        }
        val full=android.graphics.Bitmap.createBitmap(pixels,w,h,android.graphics.Bitmap.Config.ARGB_8888)
        val width=minOf(w,(h*.8).toInt())
        return android.graphics.Bitmap.createBitmap(full,(w-width)/2,0,width,h)
    }
    private fun copySurface(done:(android.graphics.Bitmap?)->Unit) {
        if(!isAttachedToWindow || !holder.surface.isValid || width<=0 || height<=0) {
            done(null)
            return
        }
        val crop=minOf(width,(height*.8).toInt())
        val x=(width-crop)/2
        val frame=android.graphics.Bitmap.createBitmap(crop,height,android.graphics.Bitmap.Config.ARGB_8888)
        try {
            android.view.PixelCopy.request(this,android.graphics.Rect(x,0,x+crop,height),frame,
                { status->done(if(status==android.view.PixelCopy.SUCCESS) frame else null) },
                android.os.Handler(android.os.Looper.getMainLooper()))
        } catch(_:IllegalArgumentException) { done(null) }
    }
    private var mesh=emptyList<Strip>()
    private var heightCm=175f
    private var aspect=1f
    @Volatile private var angle=0f
    @Volatile private var zoom=1f
    @Volatile private var pan=0f
    private var lastX=0f
    private var lastY=0f
    private val scale=ScaleGestureDetector(ctx,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScale(d:ScaleGestureDetector):Boolean {
            zoom=(zoom*d.scaleFactor).coerceIn(.65f,8f)
            return true
        }
    })
    init {
        setEGLConfigChooser(true)
        setRenderer(this)
        renderMode=RENDERMODE_WHEN_DIRTY
    }
    fun pose(degrees:Float) {
        angle=degrees
        zoom=1f
        pan=0f
        requestRender()
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        scale.onTouchEvent(e)
        if(e.actionMasked==MotionEvent.ACTION_MOVE && e.pointerCount==1) {
            angle+=(e.x-lastX)*.48f
            pan=(pan-(e.y-lastY)/height.coerceAtLeast(1)/zoom).coerceIn(-.5f,.5f)
        }
        val i=if(e.actionMasked==MotionEvent.ACTION_POINTER_UP && e.actionIndex==0) 1 else 0
        lastX=e.getX(i)
        lastY=e.getY(i)
        requestRender()
        return true
    }
    fun portrait() {
        angle=0f
        pan=-.436f
        zoom=5.6f
        requestRender()
    }
    @Volatile var dark=false
    @Volatile var clay=false
    private class Strip(surface:Surface) {
        val color=surface.color
        val isSkin=surface.name in setOf("face","ear","finger","thumb","neck","palm")
        val rows=surface.rows.size
        val columns=surface.rows.first().size
        private fun buffer()=ByteBuffer.allocateDirect(rows*columns*12).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val tex=if(isSkin) buffer() else null
        val points=buffer()
        val normals=buffer()
        val count=(rows-1)*(columns+1)*2
        val indices=ByteBuffer.allocateDirect(count*2).order(ByteOrder.nativeOrder()).asShortBuffer()
        init {
            val grid=surface.rows
            for(j in grid.indices) for(i in 0 until columns) {
                val p=grid[j][i]
                tex?.put(((p.x+p.z*.43)/5).toFloat())?.put((p.y/5).toFloat())
                points.put(p.x.toFloat()).put(p.y.toFloat()).put(p.z.toFloat())
                val up=grid[min(rows-1,j+1)][i]-grid[max(0,j-1)][i]
                val around=grid[j][(i+1)%columns]-grid[j][(i+columns-1)%columns]
                val n=up.cross(around)
                val len=max(1e-12,n.length())
                normals.put((n.x/len).toFloat()).put((n.y/len).toFloat()).put((n.z/len).toFloat())
            }
            for(j in 0 until rows-1) for(i in 0..columns) {
                val offset=j*columns+i%columns
                indices.put(offset.toShort()).put((offset+columns).toShort())
            }
            indices.rewind()
            tex?.rewind()
            points.rewind()
            normals.rewind()
        }
    }
    private val generation=java.util.concurrent.atomic.AtomicLong()
    fun update(values:Map<String,Double>,female:Boolean,scan:Scan?=null) {
        val copy=values.toMap()
        val token=generation.incrementAndGet()
        queueEvent {
            if(token==generation.get()) {
                val parts=Anatomy(copy,female).surfaces
                torso=Torso(parts.first { it.name=="suit" }.rows)
                arms=parts.filter { it.name=="sleeve" }.map { Torso(it.rows) }
                torso?.let { drape?.reset(it,arms) }
                layer=scan?.let { FaceLayer(it,parts.first { s->s.name=="face" }) }
                val features=setOf("eye","pupil","iris","lip","brow","nostril")
                mesh=parts.filterNot { scan!=null && it.name in features }.map { Strip(it) }
                heightCm=copy.getValue("height").toFloat()
            }
        }
        requestRender()
    }
    override fun onSurfaceCreated(g:GL10,config:EGLConfig) {
        texture=0
        uploaded=null
        textileId=0
        boundPattern=null
        skinId=skinTexture(g)
        if(dark) g.glClearColor(.08f,.08f,.08f,1f) else g.glClearColor(.96f,.96f,.96f,1f)
        g.glEnable(GL_DEPTH_TEST)
        g.glEnable(GL_LIGHTING)
        g.glEnable(GL_LIGHT0)
        g.glEnable(GL_LIGHT1)
        g.glLightfv(GL_LIGHT1,GL_POSITION,floatArrayOf(.9f,.4f,-.7f,0f),0)
        g.glLightfv(GL_LIGHT1,GL_DIFFUSE,floatArrayOf(.46f,.49f,.55f,1f),0)
        g.glLightfv(GL_LIGHT0,GL_DIFFUSE,floatArrayOf(.82f,.8f,.77f,1f),0)
        g.glMaterialfv(GL_FRONT_AND_BACK,GL_SPECULAR,floatArrayOf(.085f,.08f,.075f,1f),0)
        g.glMaterialf(GL_FRONT_AND_BACK,GL_SHININESS,24f)
        g.glLightfv(GL_LIGHT0,GL_POSITION,floatArrayOf(-.6f,.9f,1f,0f),0)
        g.glLightModelfv(GL_LIGHT_MODEL_AMBIENT,floatArrayOf(.39f,.4f,.44f,1f),0)
        g.glMaterialfv(GL_FRONT_AND_BACK,GL_DIFFUSE,floatArrayOf(.57f,.61f,.66f,1f),0)
        g.glEnableClientState(GL_VERTEX_ARRAY)
        g.glEnableClientState(GL_NORMAL_ARRAY)
    }
    override fun onSurfaceChanged(g:GL10,w:Int,h:Int) {
        screenWidth=w
        screenHeight=h
        aspect=w.toFloat()/h.coerceAtLeast(1)
        g.glViewport(0,0,w,h)
    }
    override fun onDrawFrame(g:GL10) {
        g.glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        val half=heightCm*max(.545f,.32f/aspect)/zoom
        g.glMatrixMode(GL_PROJECTION)
        g.glLoadIdentity()
        g.glOrthof(-half*aspect,half*aspect,-half,half,-300f,300f)
        g.glMatrixMode(GL_MODELVIEW)
        g.glLoadIdentity()
        g.glTranslatef(0f,heightCm*(pan-.5f),0f)
        g.glRotatef(angle,0f,1f,0f)
        for(strip in mesh) {
            g.glVertexPointer(3,GL_FLOAT,0,strip.points)
            g.glNormalPointer(GL_FLOAT,0,strip.normals)
            val c=if(clay) 0x9ca5ae else strip.color
            g.glMaterialfv(GL_FRONT_AND_BACK,GL_DIFFUSE,floatArrayOf(
                (c shr 16)/255f,((c shr 8) and 255)/255f,(c and 255)/255f,1f),0)
            if(!clay && strip.tex!=null) {
                g.glEnable(GL_TEXTURE_2D)
                g.glBindTexture(GL_TEXTURE_2D,skinId)
                g.glEnableClientState(GL_TEXTURE_COORD_ARRAY)
                g.glTexCoordPointer(2,GL_FLOAT,0,strip.tex)
            }
            g.glDrawElements(GL_TRIANGLE_STRIP,strip.count,GL_UNSIGNED_SHORT,strip.indices)
            if(!clay && strip.tex!=null) {
                g.glDisableClientState(GL_TEXTURE_COORD_ARRAY)
                g.glDisable(GL_TEXTURE_2D)
            }
        }

        renderCloth(g)
        val face=layer
        if(face!=null && !clay) {
            if(texture==0) {
                val id=IntArray(1)
                g.glGenTextures(1,id,0)
                texture=id[0]
            }
            face.draw(g,texture,uploaded!==face.photo)
            uploaded=face.photo
        } else if(texture!=0) {
            g.glDeleteTextures(1,intArrayOf(texture),0)
            texture=0
            uploaded=null
        }
        pending?.let { done->
            pending=null
            val image=runCatching { readFrame(g) }
                .onFailure { android.util.Log.w("TryCheck","Using surface copy",it) }.getOrNull()
            if(image!=null) post { done(image) }
            else postOnAnimation { postOnAnimation { copySurface(done) } }
        }
    }
}
