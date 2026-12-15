package io.github.baixhe.tryon

import kotlin.math.*

enum class Fabric(val label:String,val stretch:Double,val bend:Double,val damping:Double) {
    KNIT("针织",.00004,.002,.986),
    COTTON("棉布",.000009,.00052,.981),
    DENIM("牛仔",.000002,.00005,.966)
}

// Polar cross sections of the actual rendered torso. Centimetres, seconds.
class Torso(rows:List<List<V>>) {
    val low=rows.first().first().y
    val high=rows.last().first().y
    private val count=128
    private val levels=rows.map { it.first().y }.toDoubleArray()
    private val horizontal=rows.map { row->(row.maxOf { it.x }+row.minOf { it.x })*.5 }.toDoubleArray()
    fun axis(j:Int,f:Double)=horizontal[j]+f*(horizontal[j+1]-horizontal[j])
    private val center=rows.map { row->(row.maxOf { it.z }+row.minOf { it.z })*.5 }.toDoubleArray()
    private val radii=Array(rows.size) { j->
        val row=rows[j]
        DoubleArray(count) { k->
            val t=2*PI*k/count
            val x=cos(t)
            val z=sin(t)
            // Ray/edge intersection, independent of the ring's eccentricity.
            var radius=0.0
            for(i in row.indices) {
                val a=row[i]
                val b=row[(i+1)%row.size]
                val u=(a.x-horizontal[j])*z-(a.z-center[j])*x
                val v=(b.x-horizontal[j])*z-(b.z-center[j])*x
                if(u*v<=0 && abs(u-v)>1e-10) {
                    val f=u/(u-v)
                    radius=max(radius,(a.x-horizontal[j]+f*(b.x-a.x))*x+(a.z-center[j]+f*(b.z-a.z))*z)
                }
            }
            radius
        }
    }
    fun repel(p:DoubleArray,i:Int,padding:Double=.36) {
        val y=p[i+1]
        if(y<low || y>high) return
        val j=level(y)
        val f=fraction(j,y)
        val dx=p[i]-axis(j,f)
        val dz=p[i+2]-origin(j,f)
        val d=sqrt(dx*dx+dz*dz)
        val r=radius(j,f,atan2(dz,dx))+padding
        if(d>=r) return
        if(d<1e-8) { p[i]+=r; return }
        p[i]+=dx*(r/d-1)
        p[i+2]+=dz*(r/d-1)
    }
    fun level(y:Double):Int {
        val i=levels.binarySearch(y)
        return (if(i<0) -i-2 else i).coerceIn(0,levels.size-2)
    }
    fun fraction(j:Int,y:Double)=((y-levels[j])/(levels[j+1]-levels[j])).coerceIn(0.0,1.0)
    fun origin(j:Int,f:Double)=center[j]+f*(center[j+1]-center[j])
    fun radius(j:Int,f:Double,angle:Double):Double {
        val u=(angle/(2*PI)+2)*count
        val a=u.toInt()%count
        val b=(a+1)%count
        val s=u-u.toInt()
        return (1-f)*(radii[j][a]*(1-s)+radii[j][b]*s)+f*(radii[j+1][a]*(1-s)+radii[j+1][b]*s)
    }
}

class Cloth(private val torso:Torso, val fabric:Fabric,val ease:Double,
    val cut:Cut=Cut.VEST,private val sleeve:Boolean=false,
    private val obstacles:List<Torso> = emptyList()) {
    private val self=ParticleContacts(W,W*H,if(sleeve) .53 else 1.28)
    companion object { const val W=40; const val H=23; const val DT=1.0/90 }
    private class Link(val a:Int,val b:Int,val rest:Double,val compliance:Double) { var lambda=0.0 }
    private val links=ArrayList<Link>()
    val xyz=DoubleArray(W*H*3)
    private val old=DoubleArray(xyz.size)
    private val fixed=BooleanArray(W*H)
    private fun id(j:Int,i:Int)=j*W+(i+W)%W
    private fun connect(a:Int,b:Int,c:Double) {
        val x=xyz[a*3]-xyz[b*3]
        val y=xyz[a*3+1]-xyz[b*3+1]
        val z=xyz[a*3+2]-xyz[b*3+2]
        links+=Link(a,b,sqrt(x*x+y*y+z*z),c/(DT*DT))
    }
    init {
        for(j in 0 until H) for(i in 0 until W) {
            val t=2*PI*i/W
            val u=j.toDouble()/(H-1)
            val collar=if(sleeve) torso.high-1.4 else torso.high-1.0-abs(sin(t)).pow(5)*(if(sin(t)>0) 8 else 3)
            val hem=if(sleeve) collar-(collar-torso.low)*cut.sleeve else torso.low+(torso.high-torso.low)*cut.hem
            val y=hem+(collar-hem)*u
            val level=torso.level(y)
            val f=torso.fraction(level,y)
            val radius=torso.radius(level,f,t)+.68+ease*(1-u*u)
            val n=id(j,i)
            fixed[n]=j==H-1 && (sleeve || abs(cos(t))>.6)
            xyz[n*3]=torso.axis(level,f)+radius*cos(t)
            xyz[n*3+1]=y
            xyz[n*3+2]=torso.origin(level,f)+radius*sin(t)
        }
        xyz.copyInto(old)
        for(j in 0 until H) for(i in 0 until W) {
            val n=id(j,i)
            connect(n,id(j,i+1),fabric.stretch)
            connect(n,id(j,i+2),fabric.bend)
            if(j+1<H) {
                connect(n,id(j+1,i),fabric.stretch)
                connect(n,id(j+1,i+1),fabric.stretch*5)
                connect(n,id(j+1,i-1),fabric.stretch*5)
            }
            if(j+2<H) connect(n,id(j+2,i),fabric.bend)
        }
    }
    private fun constrain(link:Link) {
        val a=link.a*3
        val b=link.b*3
        val wa=if(fixed[link.a]) 0.0 else 1.0
        val wb=if(fixed[link.b]) 0.0 else 1.0
        val x=xyz[a]-xyz[b]
        val y=xyz[a+1]-xyz[b+1]
        val z=xyz[a+2]-xyz[b+2]
        val dist=sqrt(x*x+y*y+z*z).coerceAtLeast(1e-8)
        val dl=(link.rest-dist-link.compliance*link.lambda)/(wa+wb+link.compliance)
        link.lambda+=dl
        val d=dl/dist
        xyz[a]+=wa*x*d; xyz[a+1]+=wa*y*d; xyz[a+2]+=wa*z*d
        xyz[b]-=wb*x*d; xyz[b+1]-=wb*y*d; xyz[b+2]-=wb*z*d
    }
    fun clearance(n:Int,project:Boolean=false):Double {
        val i=n*3
        val j=torso.level(xyz[i+1])
        val f=torso.fraction(j,xyz[i+1])
        val x=xyz[i]-torso.axis(j,f)
        val z=xyz[i+2]-torso.origin(j,f)
        val r=sqrt(x*x+z*z).coerceAtLeast(1e-9)
        val gap=r-torso.radius(j,f,atan2(z,x))
        if(project && gap<.48) {
            xyz[i]+=(.48-gap)*x/r
            xyz[i+2]+=(.48-gap)*z/r
        }
        return gap
    }
    fun step(wind:Double=0.0) {
        for(n in fixed.indices) if(!fixed[n]) {
            val u=1.0-(n/W).toDouble()/(H-1)
            for(k in 0..2) {
                val i=n*3+k
                val current=xyz[i]
                val a=when(k) { 0->wind*u*u; 1-> -981.0; else->wind*.27*u }
                xyz[i]+=(current-old[i])*fabric.damping+a*DT*DT
                old[i]=current
            }
        }
        for(link in links) link.lambda=0.0
        repeat(5) {
            for(link in links) constrain(link)
            if(it==4) self.project(xyz,fixed)
            for(n in fixed.indices) if(!fixed[n]) {
                if(it==2 || it==4) for(obstacle in obstacles) obstacle.repel(xyz,n*3)
                clearance(n,true)
            }
        }
    }
}
