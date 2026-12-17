package io.github.baixhe.tryon

import kotlin.math.*

data class Measure(val key:String, val label:String, val min:Int, val max:Int,
                   val male:Double, val female:Double, val guide:String)
// Male profile: campus sample for height and torso, supplemented by
// young-adult shoulder, neck and arm data and estimated limb dimensions.
// See README for the sample populations and estimation choices.
val baseMeasures = listOf(
    Measure("height","身高",140,210,173.3,163.0,"赤脚站直，从地面量到头顶"),
    Measure("head","头围",45,70,57.0,55.0,"经过眉弓上方和后脑最突出点绕一周"),
    Measure("neck","颈围",24,60,37.5,33.0,"在颈部中段水平绕一周"),
    Measure("shoulder","肩宽",28,65,44.7,38.0,"左右肩峰之间的直线距离"),
    Measure("chest","胸围",60,155,86.6,88.0,"自然呼吸，经过胸部最丰满处水平绕一周"),
    Measure("waist","腰围",45,155,76.2,68.0,"肋骨下缘与髋骨上缘中点水平绕一周"),
    Measure("hip","臀围",65,165,92.7,94.0,"经过臀部最突出点水平绕一周"),
    Measure("inside","内侧腿长",48,110,79.0,74.0,"从裆部垂直量至地面"),
    Measure("arm","臂长",40,85,58.4,54.0,"手臂放松，从肩峰量到腕骨"),
    Measure("upper","上臂围",15,60,28.5,26.0,"上臂放松，在最粗处绕一周"),
    Measure("lower","前臂围",13,48,25.0,22.0,"在前臂最粗处绕一周"),
    Measure("wrist","腕围",10,30,16.5,15.0,"腕骨上方最细处绕一周"),
    Measure("thigh","大腿围",30,95,52.5,53.0,"站立，在大腿根部最粗处绕一周"),
    Measure("calf","小腿围",20,65,36.0,34.0,"在小腿最粗处水平绕一周"),
    Measure("ankle","踝围",12,40,21.5,20.0,"脚踝上方最细处绕一周"),
    Measure("foot","脚长",17,36,25.5,23.5,"站立，从脚跟量至最长脚趾")
)
val depths=listOf(
    Measure("chestDepth","胸厚",0,55,0.0,0.0,"与胸围同高度，量背部到胸前的水平直线距离，0 为自动"),
    Measure("waistDepth","腰厚",0,55,0.0,0.0,"与腰围同高度，量后腰到腹前的水平直线距离，0 为自动"),
    Measure("hipDepth","臀厚",0,55,0.0,0.0,"与臀围同高度，量臀部后缘到前缘的水平直线距离，0 为自动")
)
val measures=baseMeasures+depths
fun preset() = measures.associate { it.key to it.male } + mapOf(
    "tone" to 35.0, "muscle" to 45.0, "fat" to 45.0, "lean" to 0.0, "round" to 12.0
)
// Fixed bind-pose calibration. Never take these ratios from the editable
// starting profile: doing so would change the shape of saved measurements.
private val maleMeshCalibration=mapOf(
    "height" to 175.0, "head" to 57.0, "neck" to 38.0, "shoulder" to 44.0,
    "chest" to 96.0, "waist" to 80.0, "hip" to 96.0, "inside" to 80.0,
    "arm" to 59.0, "upper" to 31.0, "lower" to 26.0, "wrist" to 17.0,
    "thigh" to 55.0, "calf" to 37.0, "ankle" to 22.0, "foot" to 26.0,
    "muscle" to 45.0
)
internal fun meshReference():Map<String,Double> = maleMeshCalibration

fun valid(m:Map<String,Double>) = measures.all {
    (m[it.key] ?: Double.NaN) in it.min.toDouble()..it.max.toDouble()
} && depths.all {
    val d=m.getValue(it.key)
    d==0.0 || d/m.getValue(it.key.removeSuffix("Depth")) in 0.14..0.41
} && m.getValue("inside") / m.getValue("height") in 0.33..0.55 &&
    m.getValue("arm") / m.getValue("height") in 0.24..0.43

