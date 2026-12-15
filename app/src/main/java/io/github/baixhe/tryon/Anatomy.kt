package io.github.baixhe.tryon

import kotlin.math.*

val appearance=listOf(
    Measure("muscle","肌肉轮廓",0,100,45.0,30.0,"调整肩臂、腿部和躯干的局部线条"),
    Measure("fat","脂肪前后分布",0,100,45.0,45.0,"增加腹部前凸和臀部后凸，保持量体截面周长"),
    Measure("lean","上身前倾",-10,20,0.0,0.0,"以骨盆为基点向前或向后偏移，单位为度"),
    Measure("round","含胸程度",0,100,12.0,12.0,"上背弯曲并带动头部前移"),
    Measure("tone","肤色深度",0,100,35.0,35.0,"从浅到深"),
    Measure("hair","发型",0,3,1.0,2.0,"0 无发 · 1 短发 · 2 齐肩发 · 3 发髻"),
    Measure("hairTone","发色",0,100,15.0,15.0,"从黑色到浅棕色"),
    Measure("jaw","下颌宽度",65,125,100.0,90.0,"相对于基础下颌的百分比"),
    Measure("eyes","瞳距",4,8,6.4,6.1,"双眼瞳孔中心距离，单位厘米"),
    Measure("eyeSize","眼睛大小",70,125,100.0,100.0,"相对于基础眼型的百分比"),
    Measure("nose","鼻尖高度",0,100,48.0,45.0,"调节鼻梁和鼻尖向前突出程度"),
    Measure("mouth","嘴宽",3,7,5.1,4.7,"左右嘴角距离，单位厘米")
)
val fields=measures+appearance
data class V(val x:Double,val y:Double,val z:Double) {
    operator fun minus(o:V)=V(x-o.x,y-o.y,z-o.z)
    fun cross(o:V)=V(y*o.z-z*o.y,z*o.x-x*o.z,x*o.y-y*o.x)
    fun length()=sqrt(x*x+y*y+z*z)
}
data class Surface(val color:Int,val rows:List<List<V>>,val name:String)
fun circumference(row:List<V>)=row.indices.sumOf { (row[it]-row[(it+1)%row.size]).length() }

// Monotone cubic Hermite interpolation passes through every measured ring.
fun smooth(rows:List<Ring>):List<Ring> = buildList {
    for(i in 0 until rows.lastIndex) {
        val a=rows[i]
        val b=rows[i+1]
        val before=rows[max(0,i-1)]
        val after=rows[min(rows.lastIndex,i+2)]
        val dy=b.y-a.y
        add(a)
        val steps=ceil(dy/.82).toInt().coerceIn(2,10)
        for(j in 1 until steps) {
            val t=j.toDouble()/steps
            fun curve(get:(Ring)->Double):Double {
                fun slope(l:Ring,r:Ring)=if(r.y==l.y) 0.0 else (get(r)-get(l))/(r.y-l.y)
                fun tangent(u:Double,v:Double)=if(u*v<=0) 0.0 else 2*u*v/(u+v)
                val d=slope(a,b)
                return get(a)+(get(b)-get(a))*t*t*(3-2*t)+dy*t*(1-t)*
                    ((1-t)*tangent(slope(before,a),d)-t*tangent(d,slope(b,after)))
            }
            add(Ring(a.y+t*dy,curve{it.x},curve{it.z},curve{it.a},curve{it.b}))
        }
    }
    add(rows.last())
}
private fun bump(x:Double)=exp(-x*x)
private fun mix(a:Int,b:Int,t:Double):Int {
    fun c(n:Int)=(((a shr n) and 255)*(1-t)+((b shr n) and 255)*t).roundToInt()
    return (c(16) shl 16) or (c(8) shl 8) or c(0)
}
class Anatomy(private val m:Map<String,Double>,female:Boolean) {
    private fun v(key:String)=m.getValue(key)
    private val h=v("height")
    private val leg=v("inside")
    private val muscle=v("muscle")/100
    private val fat=v("fat")/100
    private val skin=mix(0xffdbc1,0x60372a,v("tone")/100)
    private val hair=mix(0x19151a,0xb58856,v("hairTone")/100)
    private val cloth=0x394553
    private val base=body(m,female)
    val surfaces=mutableListOf<Surface>()
    private fun shift(y:Double):Double {
        val d=max(0.0,y-leg*1.04)
        return d*tan(v("lean")*PI/180)+v("round")*.08*((y/h-.68)/.2).coerceIn(0.0,1.0).pow(2)
    }
    private fun oval(name:String,color:Int,x:Double,y:Double,z:Double,
                     rx:Double,ry:Double,rz:Double,tilt:Double=0.0) {
        surfaces+=Surface(color,List(13){j->
            val a=PI*((j+.002)/12.004-.5)
            List(24){i->
                val t=i*PI/12
                val dx=rx*cos(a)*cos(t)
                V(x+dx,y+ry*sin(a)+tilt*dx,z+rz*cos(a)*sin(t))
            }
        },name)
    }
    init {
        for((index,source) in base.withIndex()) {
            if(index==1) continue
            val arm=index==2 || index==5
            val foot=index==4 || index==7
            val rows=smooth(if(arm) source.drop(2) else source)
            val controls=if(index==0) depths.map { field->
                val key=field.key.removeSuffix("Depth")
                val anchor=source.first { it.tag==key && abs(it.perimeter()-v(key))<.001 }
                anchor.y to v(field.key)
            }.sortedBy { it.first } else emptyList()
            val points=rows.map { r ->
                val y=r.y
                val trunk=index==0
                val depth=shift(if(arm) h*.818 else y)
                val abdomen=bump((y-(leg+(h*.818-leg)*.35))/(h*.069))
                val glute=bump((y-leg*1.085)/(h*.047))
                val pec=bump((y-(leg+(h*.818-leg)*.745))/(h*.042))
                val raw=List(SIDES){i->
                    val t=i*2*PI/SIDES
                    val x=cos(t)
                    val z=sin(t)
                    val delta=when {
                        trunk -> fat*(.28*abdomen*max(z,0.0)+.22*glute*max(-z,0.0))+
                            muscle*(.12*pec*max(z,0.0)*bump((abs(x)-.43)/.29)+
                            .045*abdomen*cos(6*t)*z*z)
                        foot -> .16*z
                        arm -> .11*muscle*cos(2*t)*bump((y-h*.734)/(h*.05))
                        else -> .09*muscle*cos(3*t)*bump((y-leg*.81)/(leg*.19))
                    }
                    V(r.a*x*(1+delta),y,r.b*z*(1+delta))
                }
                val scale=if(foot || r.tag=="shoulder") 1.0 else r.perimeter()/circumference(raw)
                val shaped=raw.map { p->
                    if(foot) V(r.x+p.x,y,r.z+p.z-.16*r.b)
                    else V(r.x+p.x*scale,y,r.z+depth+p.z*scale)
                }
                if(!trunk || controls.none { it.second>0 }) shaped else {
                    val natural=shaped.maxOf { it.z }-shaped.minOf { it.z }
                    val idx=controls.indices.minBy { abs(y-controls[it].first) }
                    val (level,depth)=controls[idx]
                    val radius=if(y<level) controls.getOrNull(idx-1)?.let { (level-it.first)/2 } ?: 6.0
                        else controls.getOrNull(idx+1)?.let { (it.first-level)/2 } ?: 7.0
                    val t=(1-abs(y-level)/radius).coerceIn(0.0,1.0)
                    if(t==0.0 || depth==0.0) shaped else {
                        val perimeter=r.perimeter()
                        val target=natural+(min(depth,perimeter*.42)-natural)*t*t*(3-2*t)
                        fitDepth(shaped,target,perimeter)
                    }
                }
            }
            fun section(name:String,c:Int,from:Int,to:Int) {
                if(to>from) surfaces+=Surface(c,points.subList(from,to+1),name)
            }
            if(index==0 || arm) {
                val split=rows.indexOfFirst { it.y>=if(arm) source.first { it.tag=="wrist" }.y else h*.84 }
                section(if(arm) "palm" else "suit",if(arm) skin else cloth,0,split)
                section(if(arm) "sleeve" else "neck",if(arm) cloth else skin,split,rows.lastIndex)
            } else section(if(foot) "shoe" else "leg",if(foot) 0x222933 else 0x283341,0,rows.lastIndex)
            if(arm) {
                val p=rows.first()
                val depth=shift(h*.818)
                val dir=sign(p.x)
                val k=v("wrist")/17
                for(j in 0..3) {
                    val len=listOf(3.5,4.1,3.8,3.0)[j]*k
                    oval("finger",skin,p.x+dir*.24,p.y-len*.72,p.z+depth+(1.5-j)*1.42*k,
                        .86*k,len,.71*k)
                }
                oval("thumb",skin,p.x-dir*k,p.y+1.3*k,p.z+depth+3.2*k,1.05*k,3.25*k,1.03*k)
            }
        }
        face()
    }
    private fun face() {
        val head=section(h*.944,v("head"),1.19)
        val cy=h*.936
        val sy=h*.064
        val cz=shift(cy)+1
        val a=head.a
        val b=head.b
        val gap=v("eyes")/2
        fun width(u:Double)=a*(1+(v("jaw")/100-1)*bump((u+.63)/.32))
        fun front(x:Double,u:Double):Double {
            val r=sqrt(max(.0,1-u*u))
            val cheek=bump((abs(x)-a*.55)/(a*.28))*bump((u+.20)/.19)
            val eye=bump((abs(x)-gap)/1.9)*bump((u-.01)/.12)
            val bridge=bump(x/1.12)*bump((u+.13)/.265)
            val tip=bump(x/1.24)*bump((u+.268)/.102)
            return cz+b*sqrt(max(0.0,r*r-(x/width(u)).pow(2)))+
                2.65*max(0.0,-u)+.42*cheek-.36*eye+
                (.54+v("nose")*.010)*(bridge+tip)+.37*bump((u-.14)/.08)
        }
        surfaces+=Surface(skin,List(81){j->
            val u=sin(PI*(j/80.0-.5))*.99998
            val r=sqrt(1-u*u)
            List(112){i->
                val t=i*PI/56
                val x=width(u)*r*cos(t)
                val z=if(sin(t)>0) front(x,u) else cz+b*r*sin(t)+2.65*max(0.0,-u)
                V(x,cy+sy*u,z)
            }
        },"face")
        for(dir in listOf(-1,1)) {
            val x=dir*gap
            val z=front(x,0.0)
            val k=v("eyeSize")/100
            oval("ear",skin,dir*a*.99,cy-.09*sy,cz,.98,sy*.221,1.35)
            oval("eye",0xe6ddd1,x,cy,z-.05,1.34*k,.49*k,.59*k)
            oval("iris",0x44332c,x,cy,z+.45*k,.41*k,.43*k,.17*k)
            oval("pupil",0x181519,x,cy,z+.59*k,.22*k,.24*k,.078*k)
            oval("brow",hair,x,cy+sy*.14,front(x,.14),1.76*k,.24,.34,-dir*.085)
            oval("nostril",mix(skin,0x281411,.66),dir*.66,cy-.317*sy,front(dir*.66,-.317),.32,.13,.12)
        }
        for(i in 0..1) {
            val u=if(i==0) -.47 else -.523
            oval("lip",mix(skin,0x923938,.55),0.0,cy+sy*u,front(0.0,u)-.18,v("mouth")/2,.32,.46)
        }
        val style=v("hair").roundToInt()
        if(style==0) return
        surfaces+=Surface(hair,List(24){j->
            List(96){i->
                val t=i*PI/48
                val hairline=.01+.59*sin(t)+.065*cos(3*t)
                val phi=asin(hairline)+(PI/2-asin(hairline))*j/23
                V((a+.55)*cos(phi)*cos(t),cy+(sy+.72)*sin(phi),cz+(b+.75)*cos(phi)*sin(t))
            }
        },"hair")
        if(style==2) {
            oval("hair",hair,0.0,cy-sy*.84,cz-b*.63,a*1.08,sy*1.12,b*.51)
            for(d in listOf(-1,1)) oval("hair",hair,d*a*.96,cy-sy*.67,cz-1,1.6,sy*1.15,b*.47)
        }
        if(style==3) oval("bun",hair,0.0,cy+sy*.59,cz-b*.91,4.3,4.1,4.5)
    }
}

// Fit the actual deformed section, not an idealised ellipse. The perimeter
// grows monotonically with horizontal scale when depth is held fixed.
fun fitDepth(row:List<V>,target:Double,perimeter:Double):List<V> {
    val lo=row.minOf { it.z }
    val hi=row.maxOf { it.z }
    val zScale=target/(hi-lo)
    val mid=(hi+lo)*.5
    val dx=DoubleArray(row.size)
    val dz=DoubleArray(row.size)
    for(i in row.indices) {
        val delta=row[i]-row[(i+1)%row.size]
        dx[i]=delta.x*delta.x
        dz[i]=delta.z*delta.z*zScale*zScale
    }
    var low=0.0
    var high=4.0
    repeat(26) {
        val k=(low+high)/2
        var length=0.0
        for(i in dx.indices) length+=sqrt(dx[i]*k*k+dz[i])
        if(length<perimeter) low=k else high=k
    }
    return row.map { V(it.x*(low+high)/2,it.y,mid+(it.z-mid)*zScale) }
}
