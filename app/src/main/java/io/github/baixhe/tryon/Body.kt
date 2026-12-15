package io.github.baixhe.tryon

import kotlin.math.*

data class Measure(val key:String, val label:String, val min:Int, val max:Int,
                   val male:Double, val female:Double, val guide:String)
val baseMeasures = listOf(
    Measure("height","身高",140,210,175.0,163.0,"赤脚站直，从地面量到头顶"),
    Measure("head","头围",45,70,57.0,55.0,"经过眉弓上方和后脑最突出点绕一周"),
    Measure("neck","颈围",24,60,38.0,33.0,"在颈部中段水平绕一周"),
    Measure("shoulder","肩宽",28,65,44.0,38.0,"左右肩峰之间的直线距离"),
    Measure("chest","胸围",60,155,96.0,88.0,"自然呼吸，经过胸部最丰满处水平绕一周"),
    Measure("waist","腰围",45,155,80.0,68.0,"肋骨下缘与髋骨上缘中点水平绕一周"),
    Measure("hip","臀围",65,165,96.0,94.0,"经过臀部最突出点水平绕一周"),
    Measure("inside","内侧腿长",48,110,80.0,74.0,"从裆部垂直量至地面"),
    Measure("arm","臂长",40,85,59.0,54.0,"手臂放松，从肩峰量到腕骨"),
    Measure("upper","上臂围",15,60,31.0,26.0,"上臂放松，在最粗处绕一周"),
    Measure("lower","前臂围",13,48,26.0,22.0,"在前臂最粗处绕一周"),
    Measure("wrist","腕围",10,30,17.0,15.0,"腕骨上方最细处绕一周"),
    Measure("thigh","大腿围",30,95,55.0,53.0,"站立，在大腿根部最粗处绕一周"),
    Measure("calf","小腿围",20,65,37.0,34.0,"在小腿最粗处水平绕一周"),
    Measure("ankle","踝围",12,40,22.0,20.0,"脚踝上方最细处绕一周"),
    Measure("foot","脚长",17,36,26.0,23.5,"站立，从脚跟量至最长脚趾")
)
val depths=listOf(
    Measure("chestDepth","胸厚",0,55,0.0,0.0,"与胸围同高度，量背部到胸前的水平直线距离，0 为自动"),
    Measure("waistDepth","腰厚",0,55,0.0,0.0,"与腰围同高度，量后腰到腹前的水平直线距离，0 为自动"),
    Measure("hipDepth","臀厚",0,55,0.0,0.0,"与臀围同高度，量臀部后缘到前缘的水平直线距离，0 为自动")
)
val measures=baseMeasures+depths
fun preset(female:Boolean) = fields.associate { it.key to if(female) it.female else it.male }
fun valid(m:Map<String,Double>) = measures.all {
    (m[it.key] ?: Double.NaN) in it.min.toDouble()..it.max.toDouble()
} && depths.all {
    val d=m.getValue(it.key)
    d==0.0 || d/m.getValue(it.key.removeSuffix("Depth")) in 0.14..0.41
} && m.getValue("inside") / m.getValue("height") in 0.33..0.55 &&
    m.getValue("arm") / m.getValue("height") in 0.24..0.43

const val SIDES = 128
// Coordinates in centimetres. Y points up, positive Z faces the viewer.
data class Ring(val y:Double,val x:Double,val z:Double,val a:Double,val b:Double,val tag:String="") {
    fun point(i:Int):DoubleArray {
        val t = 2*PI*i/SIDES
        return doubleArrayOf(x+a*cos(t),y,z+b*sin(t))
    }
    fun perimeter():Double {
        var sum=0.0
        var prev=point(0)
        for(i in 1..SIDES) {
            val p=point(i)
            sum+=hypot(p[0]-prev[0],p[2]-prev[2])
            prev=p
        }
        return sum
    }
}
fun section(y:Double,c:Double,ratio:Double,x:Double=0.0,z:Double=0.0,tag:String=""):Ring {
    val unit=Ring(y,x,z,1.0,ratio,tag)
    val a=c/unit.perimeter()
    return unit.copy(a=a,b=a*ratio)
}
fun body(m:Map<String,Double>,female:Boolean):List<List<Ring>> {
    require(valid(m))
    fun v(k:String)=m.getValue(k)
    val h=v("height")
    val leg=v("inside")
    val s=v("shoulder")/2
    val sy=h*.818
    val waist=leg+(sy-leg)*.39
    val hip=leg+(sy-leg)*.15
    val chest=leg+(sy-leg)*.745
    val parts=mutableListOf<List<Ring>>()
    fun trunk(y:Double,key:String,r:Double,z:Double=0.0)=section(y,v(key),r,z=z,tag=key)
    val pelvis=trunk(hip,"hip",if(female) .72 else .78,-1.4)
    val bust=trunk(chest,"chest",if(female) .84 else .74,if(female) 1.5 else .6)
    val belt=trunk(waist,"waist",.78)
    val neck=trunk(h*.851,"neck",.98)
    parts+=listOf(
        Ring(leg,0.0,0.0,.1,.1),pelvis.copy(y=leg+(hip-leg)*.3,a=pelvis.a*.87,b=pelvis.b*.79),
        pelvis,pelvis.copy(y=(hip+waist)/2,a=(pelvis.a+belt.a)/2,b=(pelvis.b+belt.b)/2,z=-.5),
        belt,belt.copy(y=waist+(chest-waist)*.26,a=belt.a*.99),
        bust.copy(y=waist+(chest-waist)*.68,a=bust.a*.94,b=bust.b*(if(female) .80 else .93),z=0.0),
        bust,bust.copy(y=(chest+sy)/2,b=bust.b*.92,z=0.0),
        Ring(sy,0.0,0.0,s,bust.b*.71,"shoulder"),
        Ring(h*.832,0.0,0.0,s*.72,neck.b*1.18),neck,neck.copy(y=h*.906)
    )
    val head=trunk(h*.944,"head",1.19,1.0)
    fun skull(f:Double,k:Double,z:Double)=head.copy(y=h*f,a=head.a*k,b=head.b*k,z=z)
    parts+=listOf(skull(.872,.05,6.0),skull(.885,.61,4.0),skull(.91,.88,2.0),head,
        skull(.965,.96,.7),skull(.985,.74,.5),skull(.996,.4,.5),skull(1.0,0.0,.5))
    for(dir in listOf(-1,1)) {
        val length=v("arm")
        val spread=.20
        val drop=sqrt(1-spread*spread)
        fun arm(t:Double,c:Double,tag:String="")=section(sy-length*t*drop,c,1.1,
            dir*(s+length*t*spread),2*t,tag)
        val u=v("upper")
        val w=v("wrist")
        parts+=listOf(arm(-.03,.1),arm(.01,u*.86),arm(.10,u*1.08),arm(.26,u,"upper"),
            arm(.47,u*.87),arm(.54,v("lower")*.92),arm(.64,v("lower"),"lower"),
            arm(.86,w*1.19),arm(1.0,w,"wrist"),arm(1.09,w*1.21).let{it.copy(a=it.a*.68,b=it.b*1.16)},
            arm(1.22,w*.91).let{it.copy(a=it.a*.6)},arm(1.29,.1)).reversed()
        val dx=pelvis.a*.51*dir
        fun limb(t:Double,c:Double,tag:String="",z:Double=0.0)=section(leg*t,c,1.10,dx,z,tag)
        val thigh=v("thigh")
        val calf=v("calf")
        parts+=listOf(limb(1.08,.1),limb(1.02,thigh*.93),limb(.955,thigh,"thigh"),
            limb(.81,thigh*.93,z=.5),limb(.63,thigh*.75,z=1.0),limb(.52,calf*.98,z=1.4),
            limb(.46,calf*.92),limb(.34,calf,"calf",-1.2),limb(.23,calf*.88,z=-1.0),
            limb(.124,v("ankle"),"ankle"),limb(.065,v("ankle")*1.1),limb(.03,.1)).reversed()
        val f=v("foot")
        fun foot(t:Double,k:Double)=Ring(t*leg,dx,f*(k*.46-.18),f*.19*k,f*.5*k,"foot")
        parts+=listOf(foot(0.0,.01),foot(.002,.96),foot(.038,1.0),foot(.066,.8),foot(.104,.43),foot(.112,.02))
    }
    return parts
}
