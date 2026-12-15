package io.github.baixhe.tryon

import android.graphics.*
import android.util.Base64
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.*
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import org.json.JSONObject
import java.io.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.util.UUID
import kotlin.math.*

data class XY(val x:Float,val y:Float)
fun shirtGrid(a:XY,b:XY,c:XY,d:XY,fit:Float,length:Float):FloatArray {
    val result=FloatArray(17*17*2)
    val shoulder=hypot(a.x-b.x,a.y-b.y)
    require(shoulder>8 && ((c.y+d.y)-(a.y+b.y))>shoulder*.65f) { "请使用直立正面照" }
    var i=0
    for(j in 0..16) for(k in 0..16) {
        val u=k/16f-.5f
        val t=j/16f*length-.14f
        val width=(1.34f-.22f*t+.60f*max(0f,1-abs(t-.21f)*4))*fit
        val dx=(b.x-a.x)*.78f+(d.x-c.x)*.22f
        val dy=(b.y-a.y)*(1-t)+(d.y-c.y)*t
        result[i++]=((a.x+b.x)*(1-t)+(c.x+d.x)*t)/2+u*width*dx
        result[i++]=((a.y+b.y)*(1-t)+(c.y+d.y)*t)/2+u*width*dy+
            shoulder*.12f*abs(u)*max(0f,1-3*t)
    }
    return result
}
fun landmarks(image:Bitmap):List<XY> {
    val client=PoseDetection.getClient(PoseDetectorOptions.Builder()
        .setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE).build())
    try {
        val pose=Tasks.await(client.process(InputImage.fromBitmap(image,0)))
        val base=listOf(PoseLandmark.RIGHT_SHOULDER,PoseLandmark.LEFT_SHOULDER,
            PoseLandmark.RIGHT_HIP,PoseLandmark.LEFT_HIP).map { id->
            val p=pose.getPoseLandmark(id)
            require(p!=null && p.inFrameLikelihood>.55f) { "未找到双肩和髋部，请换一张正面半身或全身照" }
            XY(p.position.x,p.position.y)
        }
        val extra=listOf(PoseLandmark.RIGHT_ELBOW,PoseLandmark.LEFT_ELBOW,
            PoseLandmark.RIGHT_WRIST,PoseLandmark.LEFT_WRIST).mapNotNull { key->
            pose.getPoseLandmark(key)?.takeIf { it.inFrameLikelihood>.65f }?.let { XY(it.position.x,it.position.y) }
        }
        return if(extra.size==4) base+extra else base
    } finally { client.close() }
}
fun dress(person:Bitmap,shirt:Bitmap,p:List<XY>,fit:Float,length:Float):Bitmap {
    val out=person.copy(Bitmap.Config.ARGB_8888,true) ?: error("内存不足")
    val grid=poseGrid(p,fit,length)
    Canvas(out).drawBitmapMesh(shirt,16,16,grid,0,null,0,Paint(Paint.FILTER_BITMAP_FLAG))
    restoreForearms(out,person,p)
    return out
}
fun endpoint(value:String):URL {
    val u=URL(value.trim())
    require(u.protocol=="https" && u.host.isNotBlank() && u.userInfo==null &&
        u.query==null && u.ref==null && u.path.endsWith("/images/edits")) { "请填写以 /images/edits 结尾的 HTTPS 接口，不带密钥或参数" }
    return u
}
fun writeRequest(out:OutputStream,boundary:String,model:String,person:ByteArray,cloth:ByteArray) {
    fun line(s:String) { out.write((s+"\r\n").toByteArray()) }
    fun field(k:String,v:String) {
        line("--$boundary")
        line("Content-Disposition: form-data; name=\"$k\"")
        line("")
        line(v)
    }
    field("model",model)
    field("prompt","Virtual clothing try-on. Edit the first image only. Dress the person in the garment shown in the second image. Preserve face, body size, pose, hands, lighting and background. Match garment color, fabric, cut, pattern and construction. Keep the person fully clothed. Output one natural full frame image, no labels or collage.")
    for((name,bytes) in listOf("person" to person,"garment" to cloth)) {
        line("--$boundary")
        line("Content-Disposition: form-data; name=\"image[]\"; filename=\"$name.png\"")
        line("Content-Type: image/png")
        line("")
        out.write(bytes)
        line("")
    }
    line("--$boundary--")
}
