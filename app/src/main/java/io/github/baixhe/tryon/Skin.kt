package io.github.baixhe.tryon

import javax.microedition.khronos.opengles.GL10
import javax.microedition.khronos.opengles.GL10.*
import java.nio.ByteBuffer
import kotlin.random.Random
import kotlin.math.*

// Tileable multi-frequency grain for bare skin. Never applied to photos.
fun skinTexture(g:GL10):Int {
    val id=IntArray(1)
    g.glGenTextures(1,id,0)
    g.glBindTexture(GL_TEXTURE_2D,id[0])
    val random=Random(392)
    val pixels=ByteBuffer.allocateDirect(256*256*4)
    for(y in 0..255) for(x in 0..255) {
        val u=x*PI/128
        val v=y*PI/128
        val tint=(4*sin(3*u+sin(2*v))+3*cos(7*v+sin(4*u))).toInt()
        val grain=random.nextInt(-6,7)-if(random.nextInt(70)==0) 17 else 0
        val base=242+grain
        pixels.put((base+5).toByte()).put((base+tint).toByte()).put((base+tint-2).toByte()).put(255.toByte())
    }
    pixels.rewind()
    g.glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,256,256,0,GL_RGBA,GL_UNSIGNED_BYTE,pixels)
    g.glTexParameterf(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR.toFloat())
    g.glTexParameterf(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR.toFloat())
    return id[0]
}
