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
    @Volatile var clay=false
    private class Strip(surface:Surface) {
        val color=surface.color
        val rows=surface.rows.size
        val columns=surface.rows.first().size
        private fun buffer()=ByteBuffer.allocateDirect(rows*columns*12).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val points=buffer()
        val normals=buffer()
        val count=(rows-1)*(columns+1)*2
        val indices=ByteBuffer.allocateDirect(count*2).order(ByteOrder.nativeOrder()).asShortBuffer()
        init {
            val grid=surface.rows
            for(j in grid.indices) for(i in 0 until columns) {
                val p=grid[j][i]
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
            points.rewind()
            normals.rewind()
        }
    }
    private val generation=java.util.concurrent.atomic.AtomicLong()
    fun update(values:Map<String,Double>,female:Boolean) {
        val copy=values.toMap()
        val token=generation.incrementAndGet()
        queueEvent {
            if(token==generation.get()) {
                mesh=Anatomy(copy,female).surfaces.map { Strip(it) }
                heightCm=copy.getValue("height").toFloat()
            }
        }
        requestRender()
    }
    override fun onSurfaceCreated(g:GL10,config:EGLConfig) {
        g.glClearColor(.93f,.94f,.95f,1f)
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
            g.glDrawElements(GL_TRIANGLE_STRIP,strip.count,GL_UNSIGNED_SHORT,strip.indices)
        }
    }
}
