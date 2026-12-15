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
            zoom=(zoom*d.scaleFactor).coerceIn(.65f,4f)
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
    private class Strip(rows:List<Ring>) {
        val count=(rows.size-1)*(SIDES+1)*2
        private fun buffer()=ByteBuffer.allocateDirect(count*12).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val points=buffer()
        val normals=buffer()
        init {
            for(j in 0 until rows.lastIndex) for(i in 0..SIDES) for(k in j..j+1) {
                val r=rows[k]
                val p=r.point(i)
                for(value in p) points.put(value.toFloat())
                val prev=rows[max(0,k-1)].point(i)
                val next=rows[min(rows.lastIndex,k+1)].point(i)
                val t=2*PI*i/SIDES
                val nx=r.b*cos(t)
                val nz=r.a*sin(t)
                val ny=-(nx*(next[0]-prev[0])+nz*(next[2]-prev[2]))/(next[1]-prev[1])
                val norm=max(1e-9,sqrt(nx*nx+ny*ny+nz*nz))
                normals.put((nx/norm).toFloat()).put((ny/norm).toFloat()).put((nz/norm).toFloat())
            }
            points.rewind()
            normals.rewind()
        }
    }
    fun update(values:Map<String,Double>,female:Boolean) {
        val copy=values.toMap()
        queueEvent {
            mesh=body(copy,female).map { Strip(it) }
            heightCm=copy.getValue("height").toFloat()
        }
        requestRender()
    }
    override fun onSurfaceCreated(g:GL10,config:EGLConfig) {
        g.glClearColor(.93f,.94f,.95f,1f)
        g.glEnable(GL_DEPTH_TEST)
        g.glEnable(GL_LIGHTING)
        g.glEnable(GL_LIGHT0)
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
            for(j in 0 until strip.count/((SIDES+1)*2))
                g.glDrawArrays(GL_TRIANGLE_STRIP,j*(SIDES+1)*2,(SIDES+1)*2)
        }
    }
}
