package io.github.baixhe.tryon

import android.content.ContentResolver
import android.graphics.*
import android.media.FaceDetector
import android.net.Uri

data class Reference(val image:Bitmap,val fraction:Double?)

// Decode a bounded, correctly oriented local image. No persistent URI grant.
fun reference(resolver:ContentResolver,uri:Uri):Reference {
    val image=ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri)) { decoder,info,_ ->
        val factor=1024.0/maxOf(info.size.width,info.size.height)
        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSize(maxOf(2,(info.size.width*factor).toInt()/2*2),maxOf(2,(info.size.height*factor).toInt()))
    }
    val rgb=image.copy(Bitmap.Config.RGB_565,false) ?: return Reference(image,null)
    val faces=arrayOfNulls<FaceDetector.Face>(2)
    val fraction=runCatching {
        if(FaceDetector(rgb.width,rgb.height,2).findFaces(rgb,faces)!=1) return@runCatching null
        val face=faces[0] ?: return@runCatching null
        val mid=PointF()
        face.getMidPoint(mid)
        val eyes=face.eyesDistance()
        if(eyes<25 || face.confidence()<.5 || mid.x<eyes || rgb.width-mid.x<eyes) return@runCatching null
        // User calibrates the visible head width; the image alone has no cm scale.
        eyes.toDouble()/rgb.width
    }.getOrNull()
    rgb.recycle()
    return Reference(image,fraction)
}
