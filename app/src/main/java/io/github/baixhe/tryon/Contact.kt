package io.github.baixhe.tryon

import kotlin.math.*

enum class Cut(val label:String,val sleeve:Double,val hem:Double) {
    VEST("无袖",0.0,.145), CROP("短款短袖",.36,.33), TEE("常规短袖",.38,.145),
    ELBOW("中袖",.59,.12), LONG("长袖",.98,.10)
}

// Broad phase via a reusable spatial hash, narrow phase by point distance.
// Neighbours in the same cloth sheet are already coupled by XPBD links.
class ParticleContacts(private val width:Int,count:Int,private val gap:Double) {
    private val head=IntArray(4096)
    private val next=IntArray(count)
    private fun key(x:Int,y:Int,z:Int)=((x*73856093) xor (y*19349663) xor (z*83492791)) and 4095
    fun project(p:DoubleArray,pins:BooleanArray) {
        head.fill(-1)
        for(i in pins.indices) {
            val a=3*i
            val x=floor(p[a]/gap).toInt()
            val y=floor(p[a+1]/gap).toInt()
            val z=floor(p[a+2]/gap).toInt()
            for(xx in x-1..x+1) for(yy in y-1..y+1) for(zz in z-1..z+1) {
                var j=head[key(xx,yy,zz)]
                while(j>=0) {
                    val dx=abs(i%width-j%width)
                    if(abs(i/width-j/width)>2 || min(dx,width-dx)>2) {
                        val b=j*3
                        val u=p[a]-p[b]; val v=p[a+1]-p[b+1]; val w=p[a+2]-p[b+2]
                        val d2=u*u+v*v+w*w
                        if(d2<gap*gap && !(pins[i] && pins[j])) {
                            val d=sqrt(d2)
                            val s=(gap-d)/(if(pins[i] || pins[j]) 1.0 else 2.0)
                            val tx=if(d<1e-8) s else s*u/d
                            val ty=if(d<1e-8) 0.0 else s*v/d
                            val tz=if(d<1e-8) 0.0 else s*w/d
                            if(!pins[i]) { p[a]+=tx; p[a+1]+=ty; p[a+2]+=tz }
                            if(!pins[j]) { p[b]-=tx; p[b+1]-=ty; p[b+2]-=tz }
                        }
                    }
                    j=next[j]
                }
            }
            val hash=key(x,y,z)
            next[i]=head[hash]
            head[hash]=i
        }
    }
}

// Approximate the torso panel length and sleeve cut from a flat, cropped
// alpha silhouette. This is not a sewing pattern reconstruction.
fun inferCut(pixels:IntArray,w:Int,h:Int):Cut {
    require(w>=16 && h>=16)
    var left=w; var right=-1; var top=h; var bottom=-1
    for(i in pixels.indices) if(pixels[i] ushr 24>128) {
        left=min(left,i%w); right=max(right,i%w)
        top=min(top,i/w); bottom=max(bottom,i/w)
    }
    require(right-left>10 && bottom-top>10) { "未找到上衣轮廓" }
    val span=right-left+1
    val height=bottom-top+1
    var sideBottom=0
    var sides=0
    for(y in top..bottom) {
        var n=0
        for(x in left..right) if((x-left<span*.125 || right-x<span*.125) && pixels[y*w+x] ushr 24>128) n++
        if(n>span*.035) { sideBottom=y-top; sides++ }
    }
    val ratio=sideBottom.toDouble()/height
    return when {
        sides<height*.07 || (span<height*.91 && ratio>.81) -> Cut.VEST
        ratio>.72 -> Cut.LONG
        ratio>.47 -> Cut.ELBOW
        span>height*1.48 -> Cut.CROP
        else -> Cut.TEE
    }
}
