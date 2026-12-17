package io.github.baixhe.tryon

import android.view.Surface
import com.google.android.filament.*
import com.google.android.filament.gltfio.*
import java.nio.ByteBuffer
import kotlin.math.*

internal class Stage(val surface:android.view.Surface,dark:Boolean):ViewerStage {
    override val animated=true
    val engine=Engine.create()
    val chain=engine.createSwapChain(surface)
    val renderer=engine.createRenderer()
    val scene=engine.createScene()
    val entities=EntityManager.get()
    val cameraId=entities.create()
    val cam=engine.createCamera(cameraId)
    val view=engine.createView()
    val provider=UbershaderProvider(engine)
    val loader=AssetLoader(engine,provider,entities)
    val resources=ResourceLoader(engine)
    var model:FilamentAsset?=null
    val lights=mutableListOf<Int>()
    init {
        view.scene=scene; view.camera=cam
        cam.setExposure(16f,1f/125,100f)
        renderer.clearOptions=Renderer.ClearOptions().apply {
            clear=true
            val b=if(dark) .014f else .825f
            clearColor=floatArrayOf(b*.99f,b,b*1.016f,1f)
        }
        // Filament supports one directional key. The other two lights are local.
        fun add(light:LightManager.Builder){
            val id=entities.create()
            light.castShadows(false).build(engine,id)
            scene.addEntity(id)
            lights.add(id)
        }
        add(LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .direction(.83f,-.94f,-1f).color(1.04f,1f,.964f).intensity(77500f))
        add(LightManager.Builder(LightManager.Type.POINT)
            .position(1.65f,1.2f,1.6f).color(.90f,.955f,1f).falloff(6f).intensityCandela(62500f))
        add(LightManager.Builder(LightManager.Type.POINT)
            .position(1.2f,1.86f,-1.38f).color(.94f,.964f,1f).falloff(5.5f)
            .intensityCandela(if(dark) 210000f else 148000f))
        view.setAntiAliasing(com.google.android.filament.View.AntiAliasing.FXAA)
        view.setMultiSampleAntiAliasingOptions(com.google.android.filament.View.MultiSampleAntiAliasingOptions().apply {
            enabled=true;sampleCount=4
        })
        view.setAmbientOcclusionOptions(com.google.android.filament.View.AmbientOcclusionOptions().apply {
            enabled=true; radius=.071f;intensity=.58f;power=1.07f
        })
    }
    val ambient=IndirectLight.Builder().irradiance(1,floatArrayOf(.87f,.90f,.96f)).intensity(28500f).build(engine).also { scene.indirectLight=it }
    private val weights=FloatArray(3)
    private var instances=IntArray(0)
    var stature=1.75
    override fun replace(bytes:ByteArray,height:Double,template:ByteArray){
        stature=height
        val next=checkNotNull(loader.createAsset(ByteBuffer.allocateDirect(bytes.size).apply { put(bytes); rewind() }))
        resources.loadResources(next); next.releaseSourceData()
        model?.let { scene.removeEntities(it.entities); loader.destroyAsset(it) }
        model=next; scene.addEntities(next.entities)
        val rm=engine.renderableManager
        instances=next.entities.map{rm.getInstance(it)}.filter{it!=0 && rm.getMorphTargetCount(it)==3}.toIntArray()
    }
    private var lastAngle=Double.NaN
    private var lastHeight=Double.NaN
    override var framing:StudioFrame?=null
        private set
    private var guide0:String?=null
    private var aspect0=0.0
    private var zoom0=0.0
    private var center0=0.0
    private fun aim(angle:Double){
        if(angle==lastAngle && stature==lastHeight)return
        val lm=engine.lightManager
        val ca=cos(angle).toFloat();val sa=sin(angle).toFloat()
        val waist=stature.toFloat()*.60f
        lm.setDirection(lm.getInstance(lights[0]),.83f*ca-sa,-.94f,-.83f*sa-ca)
        lm.setPosition(lm.getInstance(lights[1]),1.65f*ca+1.6f*sa,waist+.12f,-1.65f*sa+1.6f*ca)
        lm.setPosition(lm.getInstance(lights[2]),1.2f*ca-1.38f*sa,waist+.82f,-1.2f*sa-1.38f*ca)
        if(lastHeight!=stature)framing=null
        lastHeight=stature;lastAngle=angle
    }
    override fun frame(w:Int,h:Int,angle:Double,zoom:Double,y:Double,seconds:Double,live:Boolean,guide:TapeGuide?):Boolean {
        Life.weights(seconds,stature,live,weights)
        for(instance in instances)engine.renderableManager.setMorphWeights(instance,weights,0)
        view.viewport=Viewport(0,0,w,h)
        val aspect=w.toDouble()/h
        aim(angle)
        if(framing==null || guide0!=guide?.key || aspect0!=aspect || zoom0!=zoom || center0!=y){
            guide0=guide?.key
            framing=StudioFrame.forGuide(stature,aspect,zoom,y,guide)
            aspect0=aspect;zoom0=zoom;center0=y
        }
        val f=checkNotNull(framing)
        val dy=f.halfHeight; val cy=f.focus
        cam.setProjection(Camera.Projection.ORTHO,-dy*aspect,dy*aspect,-dy,dy,.05,8.0)
        cam.lookAt(3*sin(angle),cy+3*tan(f.pitch),3*cos(angle),0.0,cy,0.0,0.0,1.0,0.0)
        if(!renderer.beginFrame(chain,System.nanoTime())) return false
        renderer.render(view); renderer.endFrame()
        return true
    }
    override fun close(){
        model?.let { scene.removeEntities(it.entities); loader.destroyAsset(it) }
        resources.destroy(); loader.destroy(); provider.destroyMaterials(); provider.destroy()
        lights.forEach { engine.destroyEntity(it); entities.destroy(it) }
        engine.destroyView(view); engine.destroyRenderer(renderer); engine.destroyScene(scene)
        engine.destroyIndirectLight(ambient); engine.destroyCameraComponent(cameraId); entities.destroy(cameraId)
        engine.destroySwapChain(chain); engine.flushAndWait(); engine.destroy(); surface.release()
    }
}
