package io.github.baixhe.tryon

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class TryTest {
    @Test fun fitSections() {
        for(f in listOf(true,false)) {
            val m=preset(f)+mapOf("chestDepth" to 24.0,"hipDepth" to 27.0,"waistDepth" to 20.0)
            val suit=Anatomy(m,f).surfaces.first { it.name=="suit" }
            for(d in depths) {
                val key=d.key.removeSuffix("Depth")
                val c=m.getValue(key)
                val level=body(m,f)[0].first { it.tag==key && kotlin.math.abs(it.perimeter()-c)<.001 }.y
                val row=suit.rows.first { it[0].y==level }
                assertEquals(c,circumference(row),.001)
                assertEquals(m.getValue(d.key),row.maxOf { it.z }-row.minOf { it.z },.001)
            }
            assertFalse(valid(m+("hipDepth" to 1.0)))
        }
    }
    @Test fun offlineWarp() {
        val grid=shirtGrid(XY(120f,70f),XY(280f,70f),XY(140f,290f),XY(260f,290f),1f,1.22f)
        for(j in 0..16) {
            assertEquals(200f,grid[j*34+16],.001f)
            for(i in 0..15) assertTrue(grid[j*34+i*2]<grid[j*34+i*2+2])
        }
        assertTrue(grid.last()>290f)
    }
    @Test fun networkContract() {
        for(url in listOf("http://example.com/images/edits","https://user@example.com/images/edits","https://example.com/images/edits?x=1"))
            assertTrue(runCatching { endpoint(url) }.isFailure)
        assertEquals("example.com",endpoint("https://example.com/v1/images/edits").host)
        val stream=ByteArrayOutputStream()
        writeRequest(stream,"X","modelA","pic1".toByteArray(),"pic2".toByteArray())
        val text=stream.toString("UTF-8")
        assertTrue(text.endsWith("--X--\r\n"))
        assertTrue(text.indexOf("pic1") in 0 until text.indexOf("pic2"))
        assertEquals(2,text.split("image[]").size-1)
    }
}
