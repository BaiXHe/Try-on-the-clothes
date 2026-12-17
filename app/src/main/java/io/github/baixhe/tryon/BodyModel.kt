package io.github.baixhe.tryon


import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Coordinates are fractions of standing height, Y up, Z forward. */
internal object BodyModel {
    fun deform(file:ByteArray,m:Map<String,Double>):ByteArray {
        require(valid(m))
        val src=ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)
        val count=src.int
        val offset=src.int
        val parts=List(count){ IntArray(7){src.int} }
        val result=ByteArray(src.remaining()); src.get(result)
        val b=ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN)
        val warp=Warp(m)
        val header=String(result,0,offset-8,Charsets.ISO_8859_1)
        // The contact quad has a fixed-width scale entry so the other GLB offsets stay valid.
        val placeholder="[1.750000000000001,1.750000000000001,1.750000000000001]"
        val at=header.indexOf(placeholder)
        if(at>=0){
            val metres=(warp.h/100).toFloat()
            val scale="[$metres,$metres,$metres]"
            require(scale.length<=placeholder.length)
            scale.padEnd(placeholder.length).toByteArray().copyInto(result,at)
        }
        var cursor=0
        for(part in parts){
            val id=part[0]; val size=part[1]
            val pos=offset+part[2]; val normal=offset+part[3]; val color=offset+part[4]
            val ix=offset+part[5]
            val tint=when(id){
                0-> (1.26-m.getValue("tone")*.0085).toFloat()
                else->1f
            }
            val p=FloatArray(size*3)
            val n=FloatArray(size*3)
            b.position(pos); b.asFloatBuffer().get(p)
            val rest=if(count==1) p.copyOf() else null
            for(j in p.indices step 3){
                warp.move(p,j,rest!=null)
                for(k in 0..2){
                    val idx=color+(j+k)*4
                    b.putFloat(idx,b.getFloat(idx)*tint)
                }
            }
            if(rest!=null)FormFit.fit(rest,p,b,ix,part[6],m)
            val lo=FloatArray(3){Float.POSITIVE_INFINITY}
            val hi=FloatArray(3){Float.NEGATIVE_INFINITY}
            for(i in p.indices){
                val axis=i%3
                lo[axis]=min(lo[axis],p[i])
                hi[axis]=max(hi[axis],p[i])
            }
            // bake.py reserves a fixed-width range, so binary offsets stay valid.
            cursor=header.indexOf("\"min\":",cursor)
            check(cursor>=0)
            val bounds="\"min\":[${lo.joinToString(",")}],\"max\":[${hi.joinToString(",")}]"
            require(bounds.length<=160)
            bounds.padEnd(160).toByteArray().copyInto(result,cursor)
            cursor+=160
            b.position(pos); b.asFloatBuffer().put(p)
            fun index(i:Int)=(b.getShort(ix+2*i).toInt() and 65535)*3
            for(j in 0 until part[6] step 3){
                val a=index(j);val d=index(j+1);val e=index(j+2)
                val x=p[d]-p[a];val y=p[d+1]-p[a+1];val z=p[d+2]-p[a+2]
                val u=p[e]-p[a];val v=p[e+1]-p[a+1];val w=p[e+2]-p[a+2]
                val nx=y*w-z*v;val ny=z*u-x*w;val nz=x*v-y*u
                for(k in 0..2){
                    val t=when(k){0->a;1->d;else->e}
                    n[t]+=nx;n[t+1]+=ny;n[t+2]+=nz
                }
            }
            // Smooth UV splits, retaining the hard edges recorded by the mesh baker.
            // This table is consumed before overwriting NORMAL with unit vectors.
            val group=IntArray(size){ b.getFloat(normal+it*12).toInt()*3 }
            for(vtx in group.indices){
                val root=group[vtx]; val atVertex=vtx*3
                require(root in 0..atVertex)
                if(root!=atVertex)for(c in 0..2)n[root+c]+=n[atVertex+c]
            }
            for(j in n.indices step 3){
                val root=group[j/3]
                if(root!=j){
                    n[j]=n[root];n[j+1]=n[root+1];n[j+2]=n[root+2]
                    continue
                }
                val scale=sqrt(n[j]*n[j]+n[j+1]*n[j+1]+n[j+2]*n[j+2])
                if(scale>1e-12f){n[j]/=scale;n[j+1]/=scale;n[j+2]/=scale}
                else n[j+2]=1f
            }
            b.position(normal);b.asFloatBuffer().put(n)
        }
        return result
    }
}

private class Warp(val m:Map<String,Double>){
    val ref=meshReference()
    fun value(k:String)=m.getValue(k)
    val h=value("height")
    val ratio=ref.getValue("height")/h
    fun factor(k:String)=(value(k)/ref.getValue(k)*ratio).coerceIn(.62,1.65)
    val leg=value("inside")/h
    val skull=factor("head")
    val shoulder=factor("shoulder")
    val arm=factor("arm")
    val foot=factor("foot")
    val upper=factor("upper")
    val lower=factor("lower")
    val wrist=factor("wrist")
    val calf=factor("calf")
    val thigh=factor("thigh")
    val ankle=factor("ankle")
    val neck=factor("neck")
    val muscle=(value("muscle")-ref.getValue("muscle"))*.0015
    val lean=tan(Math.toRadians(value("lean")))
    val round=(value("round")-12)*.00042
    val fat=(value("fat")-45)*.00024
    val anchors=doubleArrayOf(.46,.51,.62,.72,.815,.861,.89)
    val fit=tapePaths.keys.associateWith { tapeFit(it,h,value(it),value(it+"Depth")) }
    fun widths(z:Boolean):DoubleArray {
        fun size(k:String)=fit.getValue(k).let { if(z) it.second else it.first }
        return doubleArrayOf((size("hip")+thigh)/2,size("hip"),size("waist"),size("chest"),if(z) (size("chest")+neck)/2 else shoulder,neck,skull)
    }
    val sx=widths(false);val sz=widths(true)
    fun smooth(v:Double):Double {val k=v.coerceIn(0.0,1.0);return k*k*(3-2*k)}
    fun mix(a:Double,b:Double,t:Double)=a+(b-a)*smooth(t)
    fun scale(y:Double,s:DoubleArray):Double {
        for(i in 1..anchors.lastIndex) if(y<anchors[i])return mix(s[i-1],s[i],(y-anchors[i-1])/(anchors[i]-anchors[i-1]))
        return s.last()
    }
    fun bump(t:Double)=exp(-t*t)
    fun move(p:FloatArray,j:Int,form:Boolean){
        val sign=if(p[j]<0) -1 else 1
        val x=abs(p[j].toDouble());val y=p[j+1].toDouble();val z=p[j+2].toDouble()
        val pivot=.01
        val shoulderY=1-.18*skull.coerceIn(.8,1.2)
        var py=if(y<.46) y*leg/.46 else if(y<.82) leg+(y-.46)*(shoulderY-leg)/.36 else 1-(1-y)*(1-shoulderY)/.18
        var px=x*scale(y,sx);var pz=pivot+(z-pivot)*scale(y,sz)
        if(y<.51){
            val k=when {
                y<.08->mix(foot,ankle,y/.08)
                y<.2->mix(ankle,calf,(y-.08)/.12)
                else->mix(calf,thigh,(y-.2)/.21)
            } + muscle*bump((y-.36)/.065)
            val mid=.093-.033*smooth((y-.12)/.30)
            val t=(y-.412)/.098
            px=mix(mid*(1+.55*(sx[1]-1))+(x-mid)*k,px,t)
            pz=mix(pivot+(z-pivot)*k,pz,t)
        }
        val hand=smooth((x-.097-max(0.0,.746-y)*.66)/.034)*smooth((y-.47)/.06)*smooth((.86-y)/.077)
        // Hand vertices on the forearm must follow the arm even
        // where the original shoulder rotation fades through the inner elbow.
        val limb=smooth((x-.098)/(.023+.036*smooth((y-.70)/.08)))*
            smooth((y-.47)/.055)*smooth((.85-y)/.064)
        if(limb>0){
            val u=(.812-y)/.2
            val width=if(u<.62) mix(upper,lower,(u-.3)/.32) else mix(lower,wrist,(u-.62)/.35)
            val ax=.115+.139*u
            val az=pivot+.10*smooth((u-.54)/.78)
            val k=width+muscle*bump((u-.3)/.24)
            val pad=max(0.0,max(.094*sx[3],max(.083*sx[2],.096*sx[1]))+.023*upper-.119*shoulder)
            val clearance=pad*smooth((.82-y)/.138)
            px=mix(px,.115*shoulder+(ax-.115)*arm+(x-ax)*k+clearance,limb)
            py=mix(py,shoulderY+(y-.82)*arm,limb)
            pz=mix(pz,pivot+(az-pivot)*arm+(z-az)*k,limb)
        }
        pz+=lean*max(0.0,y-.5)+round*smooth((y-.67)/.22)+fat*(bump((y-.6)/.06)-bump((y-.5)/.045))*(1-limb)
        // Relax both arms about the shoulder, blending through the deltoids.
        val angle=(.495+.012*sign)*hand
        val dx=px-.119*shoulder
        val dy=py-shoulderY
        px+=dx*(cos(angle)-1)+dy*sin(angle)
        py+=dy*(cos(angle)-1)-dx*sin(angle)
        px-=.039*smooth((.46-y)/.4)
        // Lower the forearm around the elbow, then flex the fingers towards the palm.
        val bend=hand*smooth((.735-y)/.083)*(.418+.035*sign)
        val foreY=py-(shoulderY-.14*arm)
        val foreZ=pz-(pivot+.035*arm)
        py+=foreY*(cos(bend)-1)-foreZ*sin(bend)
        pz+=foreY*sin(bend)+foreZ*(cos(bend)-1)
        val curl=hand*smooth((.578-y)/.053)
        px-=.014*curl
        py+=.004*curl
        pz-=.009*curl
        // Offset pelvis above the supporting leg, with a small counter-tilt.
        val balance=smooth((y-.11)/.39)-.78*smooth((y-.51)/.32)
        px+=sign*.009*balance
        py+=sign*x*(.023*bump((y-.5)/.095)-.021*bump((y-.80)/.113))
        pz+=sign*.012*smooth((.42-y)/.31)
        // Restore shoulder-to-wrist reach after rotating the arms out of the bind pose.
        // The palm translates with the wrist, without stretching fingers or the thumb.
        if(limb>0){
            val reach=(shoulderY-py)/arm
            val u=((reach-.030)/.219).coerceIn(0.0,1.0)
            val drop=arm*.085*(u+.065*sin(2*PI*u))
            val elbow=bump((reach-.149)/.044)
            val palm=smooth((reach-.216)/.062)
            py-=drop*limb
            pz+=arm*limb*(.002*palm-.009*elbow+.009*smooth((reach-.145)/.113))
            px+=limb*(.004*elbow-.006*palm)
            // Ease the fingers inwards with a small turn about the wrist.
            val a=.14*palm*limb
            val ex=px-(.119*shoulder+.033*arm)
            val ez=pz-.044*arm
            px+=ex*(cos(a)-1)+ez*sin(a)
            pz+=ez*(cos(a)-1)-ex*sin(a)
            val fingers=smooth((reach-.266)/.075)*limb
            pz-=(pz-.038*arm)*.29*fingers
            px-=.006*fingers
        }
        if(y<.457){
            // Align the patella and shin with the ankle. Fade before the inseam.
            val align=smooth((.457-y)/.112)*smooth((y-.075)/.121)
            px-=(.004+.010*bump((y-.285)/.075))*align*smooth(x/.04)
            if(form && y<.12){
                val support=smooth((.101-y)/.068)
                val heel=pivot+sign*.012
                val toe=(pz-heel)
                val spread=.09*support
                val center=.058+.051*(sx[1]-1)
                val dxFoot=px-center
                px+=dxFoot*(cos(spread)-1)+toe*sin(spread)
                pz+=toe*(cos(spread)-1)-dxFoot*sin(spread)
            }
        }
        val metres=h/100
        p[j]=(sign*px*metres).toFloat();p[j+1]=(py*metres).toFloat();p[j+2]=(pz*metres).toFloat()
    }
}
