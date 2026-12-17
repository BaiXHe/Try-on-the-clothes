package io.github.baixhe.tryon

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

internal data class Anchor(val x:Double,val y:Double,val z:Double)
internal data class TapeGuide(val key:String,val traces:List<List<Anchor>>,val changed:Boolean,val savedHeight:Double){
    val ring get()=(traces.firstOrNull()?.size ?: 0)>2
    companion object {
        fun side(key:String)=key.endsWith("Depth") || key=="foot"
    }
}

/** Shared by the renderer and overlay. Coordinates are metres in the posed mesh. */
internal class Projection(val w:Int,val h:Int,val frame:StudioFrame,val turn:Double) {
    val scale=h/(2*frame.halfHeight)
    private val ct=cos(turn)
    private val st=sin(turn)
    private val cp=cos(frame.pitch)
    private val sp=sin(frame.pitch)
    fun x(p:Anchor)=(w*.5+(p.x*ct-p.z*st)*scale).toFloat()
    fun y(p:Anchor)=(h*.5-((p.y-frame.focus)*cp-(p.x*st+p.z*ct)*sp)*scale).toFloat()
}

/** Worker-confined. Only the temporary GLB's COLOR_0 can be written here. */
internal class TapeEngine(private val asset:ByteArray){
    private fun buffer(b:ByteArray)=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    private val source=buffer(asset)
    private val offset=source.getInt(4)
    private val count=source.getInt(12)
    private val pos=offset+source.getInt(16)
    private val color=offset+source.getInt(24)
    private val indices=36+offset+source.getInt(28)
    private val faces=IntArray(source.getInt(32)){(source.getShort(indices+it*2).toInt() and 65535)*3}
    private fun coords(b:ByteBuffer,start:Int=pos):FloatArray {
        b.position(start)
        return FloatArray(count*3).also {b.asFloatBuffer().get(it)}
    }
    private val rest=coords(source,36+pos)
    private var base:Map<String,Double>?=null
    private var previous=FloatArray(0)
    private val distance=FloatArray(count)
    private fun tint(b:ByteBuffer,p:FloatArray,m:Map<String,Double>,saved:Map<String,Double>,key:String):Boolean {
        // Freeze the other draft fields, including their effects on this field's legal interval.
        val old=saved.getValue(key)
        val v=m.getValue(key)
        val ref=if(old==v || old==0.0)old else {
            val range=Draft(m).range(measures.first{it.key==key})
            old.coerceIn(range.first/10.0,range.last/10.0)
        }
        if(ref==v){
            base=m;previous=p
            return false
        }
        val baseline=m+(key to ref)
        if(base!=baseline){
            previous=coords(buffer(BodyModel.deform(asset,baseline)))
            base=baseline
        }
        var peak=0f
        for(i in distance.indices){
            val j=i*3
            val x=p[j]-previous[j];val y=p[j+1]-previous[j+1];val z=p[j+2]-previous[j+2]
            distance[i]=sqrt(x*x+y*y+z*z)
            peak=max(peak,distance[i])
        }
        if(peak<1e-6f)return false
        val full=min(.010f,peak*.60f)
        for(i in distance.indices){
            val t=(distance[i]/full).coerceIn(0f,1f)
            if(t<.015f)continue
            val w=sqrt(t)
            val j=color+i*12
            b.putFloat(j,min(1f,b.getFloat(j)*(1f+.075f*w)))
            b.putFloat(j+4,b.getFloat(j+4)*(1f-.805f*w))
            b.putFloat(j+8,b.getFloat(j+8)*(1f-.982f*w))
        }
        return true
    }
    // Convex section follows a taut tape. Filter in bind space to keep arms
    // out of chest/waist/hip traces even when hands rest alongside the body.
    private fun section(p:FloatArray,y:Double,side:Int=0,arm:Boolean=false):List<Anchor>{
        val points=ArrayList<Anchor>()
        for(k in faces.indices step 3){
            var a=faces[k+2]
            for(i in k..k+2){
                val b=faces[i]
                if(p[a+1]<=y && p[b+1]>y){
                    val t=(y-p[a+1])/(p[b+1]-p[a+1])
                    val x0=rest[a]+t*(rest[b]-rest[a])
                    val y0=rest[a+1]+t*(rest[b+1]-rest[a+1])
                    val keep=when{
                        side==0->abs(x0)<.111
                        arm->x0*side>.114 && y0>.50
                        else->x0*side>0 && y0<.47
                    }
                    if(keep)points.add(Anchor(p[a]+t*(p[b]-p[a]),y,p[a+2]+t*(p[b+2]-p[a+2])))
                }
                a=b
            }
        }
        points.sortWith(compareBy<Anchor>{it.x}.thenBy{it.z})
        fun chain(input:List<Anchor>):MutableList<Anchor>{
            val out=ArrayList<Anchor>()
            for(c in input){
                while(out.size>=2){
                    val a=out[out.size-2];val b=out.last()
                    if((b.x-a.x)*(c.z-a.z)>(b.z-a.z)*(c.x-a.x))break
                    out.removeAt(out.lastIndex)
                }
                out.add(c)
            }
            if(out.isNotEmpty())out.removeAt(out.lastIndex)
            return out
        }
        val loop=chain(points)
        loop.addAll(chain(points.asReversed()))
        if(loop.size>=3)loop.add(loop.first())
        return loop
    }
    fun apply(bytes:ByteArray,m:Map<String,Double>,saved:Map<String,Double>,key:String):TapeGuide {
        val b=buffer(bytes)
        val p=coords(b)
        val h=m.getValue("height")/100
        val leg=m.getValue("inside")/100
        val arm=m.getValue("arm")/100
        val sh=h*(1-.18*(m.getValue("head")/57*1.75/h).coerceIn(.8,1.2))
        fun shoulder(side:Int):Anchor {
            val x=side*m.getValue("shoulder")/200
            var best=Double.MAX_VALUE
            var point=Anchor(x,sh,.01)
            for(j in p.indices step 3){
                if(rest[j]*side<.085 || rest[j+1] !in .775f.. .845f)continue
                val d=abs(p[j]-x)+abs(p[j+1]-sh)+.18*abs(p[j+2]-.01)
                if(d<best){
                    point=Anchor(p[j].toDouble(),p[j+1].toDouble(),p[j+2].toDouble())
                    best=d
                }
            }
            return point
        }
        fun foot():List<Anchor>{
            var heel=0.0;var toe=0.0;var x=0.0;var n=0
            for(j in p.indices step 3)if(rest[j]>0 && rest[j+1]<.045f){
                heel=min(heel,p[j+2].toDouble());toe=max(toe,p[j+2].toDouble())
                x+=p[j];n++
            }
            return listOf(Anchor(x/n,0.0,heel),Anchor(x/n,0.0,toe))
        }
        fun limb(side:Int,part:String):List<Anchor>{
            val y=when(part){
                "upper"->sh-arm*.285
                "lower"->sh-arm*.66
                "wrist"->sh-arm*.945
                "thigh"->leg*.925
                "calf"->leg*.46
                else->leg*.145
            }
            val isArm=part=="upper" || part=="lower" || part=="wrist"
            return section(p,y,side,isArm)
        }
        val paths=when(key){
            "height","inside"->listOf(listOf(Anchor(0.0,0.0,0.0),Anchor(0.0,if(key=="height")h else leg,0.0)))
            "shoulder"->listOf(listOf(shoulder(-1),shoulder(1)))
            "foot"->listOf(foot())
            "arm"->listOf(-1,1).map{side->
                val wrist=limb(side,"wrist")
                val end=if(wrist.isEmpty())Anchor(side*.145*h,sh-arm,.02)
                    else Anchor(wrist.map{it.x}.average(),sh-arm,wrist.map{it.z}.average())
                listOf(shoulder(side),end)
            }
            "upper","lower","wrist","thigh","calf","ankle"->listOf(-1,1).map{limb(it,key)}
            else->{
                val y=when(key.removeSuffix("Depth")){
                    "head"->h-(h-sh)*.34
                    "neck"->sh+(h-sh)*.22
                    "chest"->leg+(sh-leg)*.26/.36
                    "waist"->leg+(sh-leg)*.16/.36
                    "hip"->leg+(sh-leg)*.05/.36
                    else->error("Unknown measurement")
                }
                val loop=section(p,y)
                if(key.endsWith("Depth") && loop.isNotEmpty()){
                    val front=loop.maxByOrNull{it.z}!!
                    val back=loop.minByOrNull{it.z}!!
                    val x=(front.x+back.x)/2
                    listOf(listOf(back.copy(x=x),front.copy(x=x)))
                }else listOf(loop)
            }
        }
        return TapeGuide(key,paths.filter{it.size>=2},tint(b,p,m,saved,key),saved.getValue("height")/100)
    }
}
