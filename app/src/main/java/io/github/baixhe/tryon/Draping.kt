package io.github.baixhe.tryon

import android.graphics.Bitmap
import android.opengl.GLUtils
import java.nio.*
import javax.microedition.khronos.opengles.GL10
import javax.microedition.khronos.opengles.GL10.*
import kotlin.math.*

class Draping(val fabric:Fabric,val ease:Double,val pattern:Bitmap?,val cut:Cut=Cut.VEST,private val sleeve:Boolean=false) {
    private var sleeves=emptyList<Draping>()
    private var cloth:Cloth?=null
    private val w=Cloth.W
    private val h=Cloth.H
    private val triangles=ByteBuffer.allocateDirect((h-1)*(w+1)*4).order(ByteOrder.nativeOrder()).asShortBuffer()
    private fun buffer(n:Int)=ByteBuffer.allocateDirect(n*4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val xyz=buffer(w*h*3)
    private val normals=buffer(w*h*3)
    private val uv=buffer(w*h*2)
    private var remaining=0
    private var elapsed=0.0
    private var last=0L
    private var breeze=0
    private val color=when(fabric) {
        Fabric.COTTON->floatArrayOf(.82f,.48f,.33f,1f)
        Fabric.KNIT->floatArrayOf(.41f,.65f,.58f,1f)
        Fabric.DENIM->floatArrayOf(.21f,.34f,.53f,1f)
    }
    init {
        for(j in 0 until h-1) for(i in 0..w) {
            val n=j*w+i%w
            triangles.put(n.toShort()).put((n+w).toShort())
        }
        triangles.rewind()
        for(j in 0 until h) for(i in 0 until w) {
            uv.put((.5+.49*cos(i*2*PI/w)).toFloat()).put(1f-j.toFloat()/(h-1))
        }
        uv.rewind()
    }
    fun reset(body:Torso,arms:List<Torso>) {
        cloth=Cloth(body,fabric,ease,cut,sleeve,arms)
        if(!sleeve && cut.sleeve>0) sleeves=arms.map { arm->
            Draping(fabric,ease*.34,pattern,cut,true).also { it.reset(arm,listOf(body)) }
        }
        remaining=210
        last=0
        elapsed=0.0
        breeze=0
    }
    fun gust() { sleeves.forEach { it.gust() }; breeze=70; remaining=260; last=0 }
    fun draw(g:GL10,texture:Int,upload:Boolean):Boolean {
        val sim=cloth ?: return false
        val now=System.nanoTime()
        elapsed+=if(last==0L) Cloth.DT else ((now-last)/1e9).coerceIn(0.0,.045)
        last=now
        while(remaining>0 && elapsed>=Cloth.DT) {
            val wind=if(breeze>0) 1250*sin(PI*breeze/70) else 0.0
            sim.step(wind)
            if(breeze>0) breeze--
            remaining--
            elapsed-=Cloth.DT
        }
        val p=sim.xyz
        xyz.rewind()
        normals.rewind()
        for(j in 0 until h) for(i in 0 until w) {
            val n=3*(j*w+i)
            xyz.put(p[n].toFloat()).put(p[n+1].toFloat()).put(p[n+2].toFloat())
            val a=3*(min(h-1,j+1)*w+i)
            val b=3*(max(0,j-1)*w+i)
            val c=3*(j*w+(i+1)%w)
            val d=3*(j*w+(i+w-1)%w)
            val ux=p[a]-p[b]; val uy=p[a+1]-p[b+1]; val uz=p[a+2]-p[b+2]
            val vx=p[c]-p[d]; val vy=p[c+1]-p[d+1]; val vz=p[c+2]-p[d+2]
            val x=uy*vz-uz*vy; val y=uz*vx-ux*vz; val z=ux*vy-uy*vx
            val scale=1.0/max(1e-8,sqrt(x*x+y*y+z*z))
            normals.put((x*scale).toFloat()).put((y*scale).toFloat()).put((z*scale).toFloat())
        }
        xyz.rewind()
        normals.rewind()
        g.glVertexPointer(3,GL_FLOAT,0,xyz)
        g.glNormalPointer(GL_FLOAT,0,normals)
        if(pattern!=null) {
            g.glEnable(GL_TEXTURE_2D)
            g.glBindTexture(GL_TEXTURE_2D,texture)
            if(upload) {
                GLUtils.texImage2D(GL_TEXTURE_2D,0,pattern,0)
                g.glTexParameterf(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR.toFloat())
                g.glTexParameterf(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR.toFloat())
            }
            g.glEnableClientState(GL_TEXTURE_COORD_ARRAY)
            g.glTexCoordPointer(2,GL_FLOAT,0,uv)
            g.glMaterialfv(GL_FRONT_AND_BACK,GL_DIFFUSE,floatArrayOf(.94f,.94f,.94f,1f),0)
        } else g.glMaterialfv(GL_FRONT_AND_BACK,GL_DIFFUSE,color,0)
        g.glDrawElements(GL_TRIANGLE_STRIP,triangles.capacity(),GL_UNSIGNED_SHORT,triangles)
        if(pattern!=null) {
            g.glDisableClientState(GL_TEXTURE_COORD_ARRAY)
            g.glDisable(GL_TEXTURE_2D)
        }
        var active=remaining>0
        for(piece in sleeves) if(piece.draw(g,texture,false)) active=true
        return active
    }
}
