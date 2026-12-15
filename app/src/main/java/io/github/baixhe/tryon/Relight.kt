package io.github.baixhe.tryon

import android.graphics.*
import kotlin.math.*

// Optional landmarks are elbows and wrists in right, left order.
fun poseGrid(p:List<XY>,fit:Float,length:Float):FloatArray {
    val grid=shirtGrid(p[0],p[1],p[2],p[3],fit,length)
    if(p.size<8) return grid
    val span=hypot(p[0].x-p[1].x,p[0].y-p[1].y)
    for(side in 0..1) {
        val arm=p[side+4]
        val shoulder=p[side]
        val dx=(arm.x-shoulder.x).coerceIn(-span*.6f,span*.6f)
        val dy=(arm.y-shoulder.y-span*.7f).coerceIn(-span*.45f,span*.45f)
        for(j in 0..16) for(k in 0..5) {
            val index=(j*17+if(side==0) k else 16-k)*2
            val influence=(1-k/6f).pow(2)*max(0f,1-abs(j-5)/6f)
            grid[index]+=dx*influence*.64f
            grid[index+1]+=dy*influence*.55f
        }
    }
    return grid
}

// Transfer only coarse illumination, not the old shirt's high-frequency print.
fun relight(layer:Bitmap,person:Bitmap) {
    val reduced=Bitmap.createScaledBitmap(person,48,48,true)
    val light=Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(reduced,12,12,true),48,48,true)
    val shade=IntArray(48*48)
    light.getPixels(shade,0,48,0,0,48,48)
    fun luminance(c:Int)=((c shr 16 and 255)*3+(c shr 8 and 255)*6+(c and 255))/10
    for(i in shade.indices) {
        val x=i%48
        val y=i/48
        val local=luminance(reduced.getPixel(x,y))-luminance(light.getPixel(x,y))
        val v=local.coerceIn(-40,40)
        shade[i]=if(v>0) Color.argb(v/2,255,255,255) else Color.argb(-v,0,0,0)
    }
    val paint=Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode=PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
    Canvas(layer).drawBitmap(Bitmap.createBitmap(shade,48,48,Bitmap.Config.ARGB_8888),null,
        Rect(0,0,layer.width,layer.height),paint)
}
fun restoreForearms(output:Bitmap,person:Bitmap,p:List<XY>) {
    if(p.size<8) return
    val width=abs(p[1].x-p[0].x)
    val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader=BitmapShader(person,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        strokeCap=Paint.Cap.ROUND
        strokeWidth=width*.125f
        maskFilter=BlurMaskFilter(max(1f,width*.012f),BlurMaskFilter.Blur.NORMAL)
    }
    val canvas=Canvas(output)
    for(i in 0..1) {
        val elbow=p[4+i]
        val wrist=p[6+i]
        val crossed=if(i==0) wrist.x>p[0].x+width*.13f else wrist.x<p[1].x-width*.13f
        if(crossed && wrist.y<p[2+i].y && wrist.y>p[i].y) {
            canvas.drawLine(elbow.x,elbow.y,wrist.x,wrist.y,paint)
            canvas.drawCircle(wrist.x,wrist.y,width*.078f,paint)
        }
    }
}
