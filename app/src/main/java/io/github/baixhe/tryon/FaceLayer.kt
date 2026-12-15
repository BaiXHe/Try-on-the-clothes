package io.github.baixhe.tryon

import android.graphics.Bitmap
import android.opengl.GLUtils
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.facemesh.FaceMeshDetection
import com.google.mlkit.vision.facemesh.FaceMeshDetectorOptions
import java.nio.*
import javax.microedition.khronos.opengles.GL10
import javax.microedition.khronos.opengles.GL10.*
import kotlin.math.*

data class Scan(val photo:Bitmap,val vertices:List<V>,val indices:List<Int>)
fun reconstruct(photo:Bitmap):Scan? {
    val client=FaceMeshDetection.getClient(FaceMeshDetectorOptions.Builder().build())
    try {
        val face=Tasks.await(client.process(InputImage.fromBitmap(photo,0))).singleOrNull() ?: return null
        val points=face.allPoints.sortedBy { it.index }.map {
            val p=it.position
            V(p.x.toDouble(),p.y.toDouble(),p.z.toDouble())
        }
        val indices=face.allTriangles.flatMap { tri->tri.allPoints.map { it.index } }
        if(points.size!=468 || indices.isEmpty() || indices.any { it !in points.indices }) return null
        if(points[454].x-points[234].x<80 || points[152].y-points[10].y<90) return null
        return Scan(photo,points,indices)
    } finally { client.close() }
}

// Register image-space landmarks to the avatar, relative depth is not metric.
class FaceLayer(private val scan:Scan,head:Surface) {
    private val coords=ByteBuffer.allocateDirect(scan.vertices.size*12).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val uv=ByteBuffer.allocateDirect(scan.vertices.size*8).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val index=ByteBuffer.allocateDirect(scan.indices.size*2).order(ByteOrder.nativeOrder()).asShortBuffer()
    val photo=scan.photo
    init {
        val p=scan.vertices
        val left=p[234]
        val right=p[454]
        val eyeY=(p[33].y+p[263].y)/2
        val middle=head.rows[head.rows.size/2]
        val radius=middle.maxOf { it.x }
        val cy=middle[0].y
        val sy=(head.rows.last()[0].y-cy)
        val depth=p[1].z
        val span=right.x-left.x
        for(q in p) {
            val u=if(q.y<eyeY) (eyeY-q.y)/max(1.0,eyeY-p[10].y)*.66
                else (eyeY-q.y)/max(1.0,p[152].y-eyeY)*.946
            val y=cy+sy*u
            val x=(q.x-(right.x+left.x)/2)*1.84*radius/span
            val row=head.rows.minBy { abs(it[0].y-y) }
            val nearest=row.take(row.size/2+1).minBy { abs(it.x-x) }
            val displacement=((depth-q.z)/span*2.5).coerceIn(-1.2,.4)
            coords.put(x.toFloat()).put(y.toFloat()).put((nearest.z+1.18+displacement).toFloat())
            uv.put(q.x.toFloat()/photo.width).put(q.y.toFloat()/photo.height)
        }
        for(i in scan.indices) index.put(i.toShort())
        coords.rewind(); uv.rewind(); index.rewind()
    }
    fun draw(g:GL10,texture:Int,upload:Boolean) {
        g.glEnable(GL_TEXTURE_2D)
        g.glBindTexture(GL_TEXTURE_2D,texture)
        if(upload) {
            for(param in listOf(GL_TEXTURE_MIN_FILTER,GL_TEXTURE_MAG_FILTER))
                g.glTexParameterf(GL_TEXTURE_2D,param,GL_LINEAR.toFloat())
            for(param in listOf(GL_TEXTURE_WRAP_S,GL_TEXTURE_WRAP_T))
                g.glTexParameterf(GL_TEXTURE_2D,param,GL_CLAMP_TO_EDGE.toFloat())
            GLUtils.texImage2D(GL_TEXTURE_2D,0,photo,0)
        }
        g.glDisable(GL_LIGHTING)
        g.glDisableClientState(GL_NORMAL_ARRAY)
        g.glEnableClientState(GL_TEXTURE_COORD_ARRAY)
        g.glColor4f(1f,1f,1f,1f)
        g.glVertexPointer(3,GL_FLOAT,0,coords)
        g.glTexCoordPointer(2,GL_FLOAT,0,uv)
        g.glDrawElements(GL_TRIANGLES,scan.indices.size,GL_UNSIGNED_SHORT,index)
        g.glDisableClientState(GL_TEXTURE_COORD_ARRAY)
        g.glEnableClientState(GL_NORMAL_ARRAY)
        g.glEnable(GL_LIGHTING)
        g.glDisable(GL_TEXTURE_2D)
    }
}
