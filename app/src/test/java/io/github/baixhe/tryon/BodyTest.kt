package io.github.baixhe.tryon

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class BodyTest {
    @Test fun checkDimensions() {
        for(f in listOf(false,true)) {
            val base=preset(f)
            for(field in baseMeasures) {
                val m=base+(field.key to base.getValue(field.key)+1.3)
                val parts=body(m,f)
                assertNotEquals(body(base,f),parts)
                val rings=parts.flatten()
                assertEquals(m.getValue("height"),rings.maxOf { it.y },1e-6)
                assertEquals(0.0,rings.minOf { it.y },1e-6)
                assertEquals(m.getValue("inside"),parts.first().first().y,1e-6)
                assertEquals(m.getValue("shoulder"),rings.first { it.tag=="shoulder" }.a*2,1e-6)
                for(k in listOf("head","neck","chest","waist","hip","upper","lower","wrist","thigh","calf","ankle")) {
                    assertTrue(k,rings.any { it.tag==k && kotlin.math.abs(it.perimeter()-m.getValue(k))<.001 })
                }
                for(arm in listOf(parts[2],parts[5])) {
                    val wrist=arm.first { it.tag=="wrist" }
                    assertEquals(m.getValue("arm"),hypot(kotlin.math.abs(wrist.x)-m.getValue("shoulder")/2,
                        wrist.y-m.getValue("height")*.818),1e-5)
                }
                assertEquals(m.getValue("foot"),rings.filter { it.tag=="foot" }.maxOf { it.b }*2,1e-6)
                for(part in parts) assertTrue(part.zipWithNext().all { (a,b)->a.y<b.y })
            }
        }
    }
    @Test fun invalidInputs() {
        val m=preset(false)
        assertFalse(valid(m+("inside" to 110.0)))
        assertFalse(valid(m+("waist" to Double.NaN)))
        assertFalse(valid(m-"neck"))
    }
}
