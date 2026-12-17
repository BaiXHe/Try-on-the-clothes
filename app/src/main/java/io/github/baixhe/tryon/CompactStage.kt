package io.github.baixhe.tryon

import android.opengl.EGL14.*
import android.opengl.EGLConfig
import android.opengl.GLES20.*
import android.view.Surface
import java.nio.*
import kotlin.math.*

internal interface ViewerStage {
    val framing:StudioFrame?
    val animated:Boolean
    fun replace(bytes:ByteArray,height:Double,template:ByteArray)
    fun frame(w:Int,h:Int,angle:Double,zoom:Double,y:Double,seconds:Double,live:Boolean,guide:TapeGuide?):Boolean
    fun close()
}

/** Static-mesh path for GLES 3.0 drivers with a small vertex uniform budget.
 * The editor and measurements operate on exactly the same posed GLB. */
internal class CompactStage(private val surface:Surface,private val dark:Boolean):ViewerStage {
    override var framing:StudioFrame?=null
    override val animated=false
    private val display=eglGetDisplay(EGL_DEFAULT_DISPLAY)
    private val context:android.opengl.EGLContext
    private val window:android.opengl.EGLSurface
    private val program:Int
    private var stature=1.75
    private var count=0
    private lateinit var vertices:ByteBuffer
    private lateinit var indices:ByteBuffer
    private val offsets=IntArray(3)
    private fun bind(){check(eglMakeCurrent(display,window,window,context))}
    private fun unbind(){eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT)}
    private fun shader(kind:Int,src:String):Int {
        val id=glCreateShader(kind)
        glShaderSource(id,src);glCompileShader(id)
        val ok=IntArray(1);glGetShaderiv(id,GL_COMPILE_STATUS,ok,0)
        check(ok[0]!=0){glGetShaderInfoLog(id)}
        return id
    }
    init {
        val n=IntArray(2)
        check(eglInitialize(display,n,0,n,1))
        val cfg=arrayOfNulls<EGLConfig>(1)
        val attrs=intArrayOf(EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_DEPTH_SIZE,16,
            EGL_SURFACE_TYPE,EGL_WINDOW_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,EGL_NONE)
        check(eglChooseConfig(display,attrs,0,cfg,0,1,n,0) && n[0]>0)
        val chosen=checkNotNull(cfg[0])
        context=eglCreateContext(display,chosen,EGL_NO_CONTEXT,intArrayOf(EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE),0)
        check(context!=EGL_NO_CONTEXT)
        window=eglCreateWindowSurface(display,chosen,surface,intArrayOf(EGL_NONE),0)
        check(window!=EGL_NO_SURFACE)
        bind()
        try {
            val v=shader(GL_VERTEX_SHADER,"""
                attribute vec3 point;
                attribute vec3 normal;
                attribute vec3 tint;
                uniform vec4 lens;
                uniform vec3 frame;
                varying mediump vec3 rgb;
                void main() {
                    vec3 right=vec3(lens.x,0.,-lens.y);
                    vec3 front=vec3(lens.y,0.,lens.x);
                    float z=dot(front,point);
                    float y=point.y-frame.z;
                    gl_Position=vec4(dot(right,point)*frame.x,(y*lens.z-z*lens.w)*frame.y,-(z*lens.z+y*lens.w)*.45,1.);
                    vec3 n=vec3(dot(normal,right),normal.y,dot(normal,front));
                    float light=.62+.43*max(0.,dot(n,vec3(-.54,.56,.62)))+.16*max(0.,dot(n,vec3(.9,.2,.3)));
                    rgb=vec3(.99,.86,.74)*sqrt(max(tint,vec3(0.)))*light;
                }
            """)
            val f=shader(GL_FRAGMENT_SHADER,"""
                precision mediump float;
                varying mediump vec3 rgb;
                void main(){ gl_FragColor=vec4(rgb,1.); }
            """)
            program=glCreateProgram()
            glAttachShader(program,v);glAttachShader(program,f)
            glBindAttribLocation(program,0,"point");glBindAttribLocation(program,1,"normal");glBindAttribLocation(program,2,"tint")
            glLinkProgram(program);glDeleteShader(v);glDeleteShader(f)
            glGetProgramiv(program,GL_LINK_STATUS,n,0)
            check(n[0]!=0){glGetProgramInfoLog(program)}
            glUseProgram(program)
            for(i in 0..2)glEnableVertexAttribArray(i)
            glEnable(GL_DEPTH_TEST)
            val b=if(dark).12f else .91f
            glClearColor(b,b+.006f,b+.014f,1f)
        }finally{unbind()}
    }
    override fun replace(bytes:ByteArray,height:Double,template:ByteArray){
        stature=height
        // The packed mannequin header gives exact GLB attribute offsets.
        val data=ByteBuffer.wrap(template).order(ByteOrder.LITTLE_ENDIAN)
        val start=data.getInt(4)+data.getInt(16)
        val end=start+data.getInt(12)*36
        for(i in 0..2)offsets[i]=data.getInt(16+i*4)-data.getInt(16)
        if(!::vertices.isInitialized || vertices.capacity()!=end-start){
            vertices=ByteBuffer.allocateDirect(end-start).order(ByteOrder.nativeOrder())
        }
        vertices.clear();vertices.put(bytes,start,end-start);vertices.rewind()
        if(!::indices.isInitialized){
            count=data.getInt(32)
            indices=ByteBuffer.allocateDirect(count*2).order(ByteOrder.nativeOrder())
            indices.put(bytes,data.getInt(4)+data.getInt(28),count*2);indices.rewind()
        }
    }
    override fun frame(w:Int,h:Int,angle:Double,zoom:Double,y:Double,seconds:Double,live:Boolean,guide:TapeGuide?):Boolean{
        val aspect=w.toDouble()/h
        val f=StudioFrame.forGuide(stature,aspect,zoom,y,guide)
        framing=f
        bind()
        try {
            glViewport(0,0,w,h)
            glUniform4f(glGetUniformLocation(program,"lens"),cos(angle).toFloat(),sin(angle).toFloat(),cos(f.pitch).toFloat(),sin(f.pitch).toFloat())
            glUniform3f(glGetUniformLocation(program,"frame"),(1/f.halfHeight/aspect).toFloat(),(1/f.halfHeight).toFloat(),f.focus.toFloat())
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            for(i in 0..2){
                vertices.position(offsets[i])
                glVertexAttribPointer(i,3,GL_FLOAT,false,0,vertices)
            }
            glDrawElements(GL_TRIANGLES,count,GL_UNSIGNED_SHORT,indices)
            return eglSwapBuffers(display,window)
        }finally{unbind()}
    }
    override fun close(){
        unbind()
        eglDestroySurface(display,window)
        eglDestroyContext(display,context)
        eglTerminate(display)
        surface.release()
    }
}
