package io.github.baixhe.tryon

import java.nio.ByteBuffer
import kotlin.math.*

/** Fit circumferences to the actual posed torso. A horizontal section is
 * measured with a taut tape (the perimeter of the convex hull).
 * Bind-space filtering excludes the arms even when they hang beside the waist.
 */
internal object FormFit {
    private val levels=doubleArrayOf(.51,.62,.72)
    private val names=arrayOf("hip","waist","chest")
    private val ux=DoubleArray(96){cos(PI*it/96)}
    private val uz=DoubleArray(96){sin(PI*it/96)}
    private fun blend(r:Double):Double {
        val t=r.coerceIn(0.0,1.0)
        return t*t*(3-2*t)
    }
    fun fit(rest:FloatArray,p:FloatArray,b:ByteBuffer,ix:Int,num:Int,m:Map<String,Double>) {
        val length=m.getValue("height")*.01
        val leg=m.getValue("inside")*.01
        val ref=meshReference()
        val headScale=m.getValue("head")/ref.getValue("head")*ref.getValue("height")/m.getValue("height")
        val shoulder=length*(1-.18*headScale.coerceIn(.8,1.2))
        val xx=DoubleArray(1024)
        val zz=DoubleArray(1024)
        for(j in levels.indices){
            val target=m.getValue(names[j])*.01
            val wantedDepth=m.getValue(names[j]+"Depth")*.01
            val h=levels[j]
            val y=leg+(shoulder-leg)*(h-.46)/.36
            var count=0
            for(k in 0 until num step 3){
                val offset=ix+k*2
                var a=(b.getShort(offset+4).toInt() and 65535)*3
                for(q in 0..2){
                    val c=(b.getShort(offset+q*2).toInt() and 65535)*3
                    if(p[a+1]<=y && p[c+1]>y){
                        val t=(y-p[a+1])/(p[c+1]-p[a+1])
                        val bx=rest[a]+(rest[c]-rest[a])*t
                        if(abs(bx)<.111 && count<xx.size){
                            xx[count]=p[a]+(p[c]-p[a])*t
                            zz[count]=p[a+2]+(p[c+2]-p[a+2])*t
                            count++
                        }
                    }
                    a=c
                }
            }
            if(count<10)continue
            var x0=xx[0];var x1=x0;var z0=zz[0];var z1=z0
            for(i in 1 until count){
                x0=min(x0,xx[i]);x1=max(x1,xx[i])
                z0=min(z0,zz[i]);z1=max(z1,zz[i])
            }
            val cx=(x0+x1)/2;val cz=(z0+z1)/2
            if(z1-z0<.01 || x1-x0<.01)continue
            val sx:Double;val sz:Double
            if(wantedDepth==0.0){
                sx=(target/perimeter(xx,zz,count,1.0,1.0)).coerceIn(.8,1.22)
                sz=sx
            }else{
                sz=(wantedDepth/(z1-z0)).coerceIn(.76,1.28)
                var left=.76;var right=1.28
                repeat(14){
                    val mid=(left+right)*.5
                    if(perimeter(xx,zz,count,mid,sz)<target)left=mid else right=mid
                }
                sx=(left+right)*.5
            }
            val low=if(j==0) .44 else levels[j-1]
            val high=if(j==2) .805 else levels[j+1]
            for(v in rest.indices step 3){
                val by=rest[v+1].toDouble()
                if(by<=low || by>=high)continue
                val weight=blend(if(by<h)(by-low)/(h-low) else (high-by)/(high-h))*blend((.127-abs(rest[v]))/.021)
                p[v]= (p[v]+(p[v]-cx)*(sx-1)*weight).toFloat()
                p[v+2]=(p[v+2]+(p[v+2]-cz)*(sz-1)*weight).toFloat()
            }
        }
        clearHands(rest,p,length)
    }

    // Sample the outer body on a grid in the sagittal plane. Only the
    // downstream arm is offset, so the chest, waist and hip tapes stay fixed.
    private fun clearHands(rest:FloatArray,p:FloatArray,h:Double){
        val scale=160.0/h
        val stride=80
        val grid=FloatArray(stride*160*2)
        for(i in rest.indices step 3){
            if(abs(rest[i])>.112f || rest[i+1]>.72f)continue
            val y=(p[i+1]*scale).toInt()
            val z=(p[i+2]*scale+40).toInt()
            if(y !in 1..158 || z !in 1..78)continue
            val k=(if(p[i]<0)160 else 0)*stride+y*stride+z
            grid[k]=max(grid[k],abs(p[i]))
        }
        val push=DoubleArray(2)
        for(i in rest.indices step 3){
            if(abs(rest[i])<.205f || rest[i+1]>.636f)continue
            val y=(p[i+1]*scale).toInt()
            val z=(p[i+2]*scale+40).toInt()
            if(y !in 2..157 || z !in 2..77)continue
            val side=if(p[i]<0)1 else 0
            val k=(y+side*160)*stride+z
            var outer=0f
            for(row in -2..2)for(col in -2..2)outer=max(outer,grid[k+row*stride+col])
            push[side]=max(push[side],outer+.008*h-abs(p[i]))
        }
        if(push[0]==0.0 && push[1]==0.0)return
        for(i in rest.indices step 3){
            if(abs(rest[i])<.12f)continue
            val w=blend((abs(rest[i])-.12)/.082)*blend((.76-rest[i+1])/.12)
            val step=if(p[i]<0)-push[1] else push[0]
            p[i]+=(step.coerceIn(-.07*h,.07*h)*w).toFloat()
        }
    }
    private fun perimeter(x:DoubleArray,z:DoubleArray,count:Int,sx:Double,sz:Double):Double{
        var sum=0.0
        for(k in ux.indices){
            val a=ux[k]*sx;val b=uz[k]*sz
            var low=Double.POSITIVE_INFINITY;var high=Double.NEGATIVE_INFINITY
            for(i in 0 until count){
                val d=x[i]*a+z[i]*b
                low=min(low,d);high=max(high,d)
            }
            sum+=high-low
        }
        return sum*PI/ux.size
    }
}
