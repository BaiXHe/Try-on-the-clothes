package io.github.baixhe.tryon

import kotlin.math.*
import java.util.Locale

internal val categories=listOf("基础","躯干","上肢","下肢","厚度")
internal val groups=listOf(
    listOf("height","head","neck","shoulder"),
    listOf("chest","waist","hip"),
    listOf("arm","upper","lower","wrist"),
    listOf("inside","thigh","calf","ankle","foot"),
    listOf("chestDepth","waistDepth","hipDepth")
).map{keys->keys.map{key->measures.first{it.key==key}}}
internal fun fmt(v:Double)=String.format(Locale.ROOT,"%.1f",v)
// Optional build-local preset. Never accept incomplete or out-of-range profiles.
internal fun profileDefaults(stream:java.io.InputStream):Map<String,Double>{
    val p=java.util.Properties().apply {load(stream)}
    val values=preset().toMutableMap()
    for(f in measures){
        val v=p.getProperty(f.key)?.toDoubleOrNull() ?: return preset()
        if(!v.isFinite() || v<f.min || v>f.max)return preset()
        values[f.key]=(v*10).roundToInt()/10.0
    }
    return if(valid(values))values else preset()
}
internal fun readSaved(defaults:Map<String,Double> = preset(),get:(String,Int)->Int):Map<String,Double>{
    val m=defaults.toMutableMap()
    for(f in measures)m[f.key]=get(f.key,(defaults.getValue(f.key)*10).roundToInt())/10.0
    return if(valid(m))m else defaults
}
internal class Draft(saved:Map<String,Double>,val defaults:Map<String,Double> = preset()){
    var original=saved.toMap()
        private set
    var values=original
        private set
    val dirty get()=values!=original
    fun resume(m:Map<String,Double>){ if(valid(m))values=m.toMap() }
    fun restore(){values=defaults}
    fun cancel(){values=original}
    fun commit(){original=values}
    fun change(f:Measure,v:Double):String?{
        if(!v.isFinite() || v<f.min || v>f.max)return "请输入 ${f.min}–${f.max} cm"
        val next=values+(f.key to (v*10).roundToInt()/10.0)
        for(d in depths){
            val t=next.getValue(d.key)
            if(t!=0.0 && t/next.getValue(d.key.removeSuffix("Depth")) !in .14.. .41)
                return d.label+"与围度不符，厚度填 0 可恢复自动"
        }
        if(!valid(next))return "请核对身高、内侧腿长和臂长比例"
        values=next
        return null
    }
    fun range(f:Measure):IntRange{
        val h=values.getValue("height")
        val r=when(f.key){
            "inside"->.33*h.. .55*h
            "arm"->.24*h.. .43*h
            "height"->max(values.getValue("arm")/.43,values.getValue("inside")/.55)..min(values.getValue("arm")/.24,values.getValue("inside")/.33)
            else->{
                val depth=values[f.key+"Depth"] ?: 0.0
                if(f in depths){
                    val around=values.getValue(f.key.removeSuffix("Depth"))
                    .14*around.. .41*around
                }else if(depth>0)depth/.41..depth/.14 else f.min.toDouble()..f.max.toDouble()
            }
        }
        return max(f.min*10,ceil(r.start*10-1e-7).toInt())..min(f.max*10,floor(r.endInclusive*10+1e-7).toInt())
    }
}
