package io.github.baixhe.tryon

import android.content.Context
import android.graphics.*
import java.io.File
import kotlin.math.*

// Limit changes to a soft band around the warped garment silhouette.
// The face and background outside this band are copied verbatim.
fun seamWeights(alpha:IntArray,w:Int,h:Int,r:Int):IntArray {
    val inf=w+h+1
    val distance=IntArray(w*h){inf}
    fun inside(i:Int)=(alpha[i] ushr 24)>125
    for(y in 1 until h-1) for(x in 1 until w-1) {
        val i=y*w+x
        val a=inside(i)
        if(a!=inside(i-1) || a!=inside(i+1) || a!=inside(i-w) || a!=inside(i+w)) distance[i]=0
    }
    for(i in distance.indices) {
        if(i>=w) distance[i]=min(distance[i],distance[i-w]+1)
        if(i%w!=0) distance[i]=min(distance[i],distance[i-1]+1)
    }
    for(i in distance.lastIndex downTo 0) {
        if(i<distance.size-w) distance[i]=min(distance[i],distance[i+w]+1)
        if(i%w<w-1) distance[i]=min(distance[i],distance[i+1]+1)
    }
    return IntArray(w*h) { i->
        val radius=if(inside(i)) r else max(2,r/2)
        ((radius-distance[i])*400/radius).coerceIn(0,255)
    }
}
private fun Bitmap.array():IntArray=IntArray(width*height).also { getPixels(it,0,width,0,0,width,height) }
private fun model(context:Context):String {
    val path=File(context.cacheDir,"migan-6f1f3530.onnx")
    synchronized(Generator::class.java) {
        if(!path.exists()) {
            val tmp=File(context.cacheDir,"migan.part")
            context.assets.open("migan.onnx").use { stream->tmp.outputStream().use { stream.copyTo(it) } }
            check(tmp.renameTo(path))
        }
    }
    return path.path
}
fun fuse(ctx:Context,person:Bitmap,shirt:Bitmap,p:List<XY>,fit:Float,length:Float):Bitmap {
    val w=person.width
    val h=person.height
    val layer=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val grid=poseGrid(p,fit,length)
    Canvas(layer).drawBitmapMesh(shirt,16,16,grid,0,null,0,Paint(Paint.FILTER_BITMAP_FLAG))
    relight(layer,person)
    val rect=Rect()
    val factor=min(1.0,768.0/max(w,h))
    val sw=max(64,(w*factor).roundToInt())
    val sh=max(64,(h*factor).roundToInt())
    val small=Bitmap.createScaledBitmap(layer,sw,sh,true)
    val weights=seamWeights(small.array(),sw,sh,max(4,(min(sw,sh)*.024).roundToInt()))
    require(weights.any { it>0 }) { "未检测到服装边缘，请检查上衣透明背景" }
    val out=person.copy(Bitmap.Config.ARGB_8888,true) ?: error("Bitmap")
    rect.set(0,0,w,h)
    Canvas(out).drawBitmap(layer,null,rect,null)
    val src=Bitmap.createScaledBitmap(out,sw,sh,true).array()
    val n=sw*sh
    val rgb=ByteArray(n*3)
    val mask=ByteArray(n)
    for(i in src.indices) {
        rgb[i]=(src[i] shr 16).toByte()
        rgb[i+n]=(src[i] shr 8).toByte()
        rgb[i+n+n]=src[i].toByte()
        mask[i]=if(weights[i]>0) 0 else -1
    }
    val generated=Generator.fill(model(ctx),sw,sh,rgb,mask)
    for(i in src.indices) {
        src[i]=Color.argb(weights[i],generated[i].toInt() and 255,
            generated[n+i].toInt() and 255,generated[n+n+i].toInt() and 255)
    }
    val patch=Bitmap.createBitmap(src,sw,sh,Bitmap.Config.ARGB_8888)
    Canvas(out).drawBitmap(patch,null,rect,Paint(Paint.FILTER_BITMAP_FLAG))
    restoreForearms(out,person,p)
    return out
}

// Flood only background connected to the outer corners; preserve enclosed prints.
fun cutSolid(px:IntArray,w:Int,h:Int):IntArray {
    require(w>1 && h>1 && px.size==w*h)
    val corners=listOf(px[0],px[w-1],px[px.size-w],px.last())
    fun near(a:Int,b:Int):Boolean {
        val r=((a shr 16) and 255)-((b shr 16) and 255)
        val g=((a shr 8) and 255)-((b shr 8) and 255)
        val blue=(a and 255)-(b and 255)
        return r*r+g*g+blue*blue<48*48
    }
    val seed=corners.maxBy { c->corners.count { near(c,it) } }
    require(corners.count { near(it,seed) }>=3) { "请使用纯色背景服装图，或透明 PNG" }
    val queue=IntArray(px.size)
    var head=0
    var end=0
    val result=px.clone()
    fun visit(i:Int) {
        if((result[i] ushr 24)>0 && near(seed,result[i])) {
            result[i]=0
            queue[end++]=i
        }
    }
    for(x in 0 until w) { visit(x); visit(px.size-w+x) }
    for(y in 0 until h) { visit(y*w); visit(y*w+w-1) }
    while(head<end) {
        val i=queue[head++]
        if(i%w>0) visit(i-1)
        if(i%w<w-1) visit(i+1)
        if(i>=w) visit(i-w)
        if(i<px.size-w) visit(i+w)
    }
    require(end>px.size/100 && end<px.size*.965) { "无法分离前景，请换对比度更高的服装图" }
    return result
}
fun removeBackdrop(b:Bitmap):Bitmap {
    val w=b.width
    val h=b.height
    val px=cutSolid(b.array(),w,h)
    var minX=w
    var maxX=0
    var minY=h
    var maxY=0
    for(i in px.indices) if((px[i] ushr 24)>128) {
        minX=min(minX,i%w); maxX=max(maxX,i%w)
        minY=min(minY,i/w); maxY=max(maxY,i/w)
    }
    require(minX<maxX && minY<maxY) { "没有找到服装主体" }
    return Bitmap.createBitmap(px,minY*w+minX,w,maxX-minX+1,maxY-minY+1,Bitmap.Config.ARGB_8888)
}
