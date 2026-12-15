package io.github.baixhe.tryon

import org.junit.Assert.*
import org.junit.Test

class AnatomyTest {
    @Test fun renderedProfiles() {
        for(f in listOf(true,false)) for(mode in 0..3) {
            val m=preset(f)+mapOf("hair" to mode.toDouble(),"fat" to mode*33.0,
                "muscle" to 100.0,"lean" to mode*10.0-10,"round" to 70.0)
            val shapes=Anatomy(m,f).surfaces
            for(s in shapes) {
                assertTrue(s.rows.size*s.rows.first().size<65536)
                assertTrue(s.rows.all { it.size==s.rows.first().size && it.all { p->p.length().isFinite() } })
            }
            assertEquals(8,shapes.count { it.name=="finger" })
            assertEquals(2,shapes.count { it.name=="thumb" })
            assertEquals(mode>0,shapes.any { it.name=="hair" })
            val eyes=shapes.filter { it.name=="pupil" }.map { it.rows[6].map { p->p.x }.average() }
            assertEquals(m.getValue("eyes"),eyes.last()-eyes.first(),.001)
            val anchors=body(m,f)
            for((part,name) in listOf(0 to "suit",2 to "sleeve",3 to "leg")) {
                val rows=shapes.first { it.name==name }.rows
                for(key in listOf("chest","waist","hip","upper","lower","thigh","calf","ankle")) {
                    val ring=anchors[part].firstOrNull { it.tag==key && kotlin.math.abs(it.perimeter()-m.getValue(key))<.001 } ?: continue
                    val row=rows.first { it[0].y==ring.y }
                    assertEquals(key,m.getValue(key),circumference(row),.001)
                }
            }
        }
    }
}
