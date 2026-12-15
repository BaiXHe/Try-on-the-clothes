package io.github.baixhe.tryon

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ContactTest {
    @Test fun foldedSheet() {
        val sheet=ParticleContacts(8,32,.75)
        val p=DoubleArray(96){ it.toDouble() }
        val fixed=BooleanArray(32)
        fixed[0]=true
        for(i in 0..2) p[90+i]=p[i]
        sheet.project(p,fixed)
        assertEquals(0.0,p[0],.0001)
        assertEquals(.75,p[90],.0001)
    }
    @Test fun sleeveAndArm() {
        for(f in listOf(false,true)) {
            val parts=Anatomy(preset(f),f).surfaces
            val trunk=Torso(parts.first { it.name=="suit" }.rows)
            val arms=parts.filter { it.name=="sleeve" }.map { Torso(it.rows) }
            assertEquals(2,arms.size)
            val shirt=Cloth(trunk,Fabric.COTTON,2.5,Cut.TEE,false,arms)
            repeat(20) { shirt.step(200.0) }
            assertTrue(shirt.xyz.all { it.isFinite() })
            for(arm in arms) {
                val y=(arm.high+arm.low)*.5
                val j=arm.level(y)
                val f0=arm.fraction(j,y)
                val p=doubleArrayOf(arm.axis(j,f0),y,arm.origin(j,f0))
                val start=p[0]
                arm.repel(p,0)
                assertTrue(p[0]-start>1.0)
                val short=Cloth(arm,Fabric.KNIT,1.0,Cut.TEE,true,listOf(trunk))
                val long=Cloth(arm,Fabric.KNIT,1.0,Cut.LONG,true,listOf(trunk))
                assertTrue(short.xyz[1]>long.xyz[1]+12.0)
                repeat(40) { long.step(120.0) }
                assertTrue(long.xyz.all { it.isFinite() && abs(it)<250 })
                for(i in 0 until Cloth.W*Cloth.H) assertTrue(long.clearance(i)>.43)
            }
        }
    }
    @Test fun cutPlanAndElbows() {
        for((length,cut) in listOf(33 to Cut.TEE,56 to Cut.ELBOW,90 to Cut.LONG)) {
            val bitmap=IntArray(10000) { i->if(i%100 in 25..74 || i/100<length) -1 else 0 }
            assertEquals(cut,inferCut(bitmap,100,100))
        }
        val p=listOf(XY(150f,200f),XY(350f,200f),XY(175f,450f),XY(325f,450f))
        val full=p+listOf(XY(95f,320f),XY(405f,320f),XY(100f,460f),XY(400f,460f))
        val base=poseGrid(p,1f,1f)
        val warped=poseGrid(full,1f,1f)
        assertTrue(warped[170]<base[170])
        assertEquals(warped[186],base[186],.001f)
    }
}
