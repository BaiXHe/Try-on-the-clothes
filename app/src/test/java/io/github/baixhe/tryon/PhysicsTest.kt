package io.github.baixhe.tryon

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class PhysicsTest {
    @Test fun gravityWindAndContact() {
        val rows=Anatomy(preset(false),false).surfaces.first { it.name=="suit" }.rows
        val torso=Torso(rows)
        for(type in Fabric.values()) {
            val sim=Cloth(torso,type,2.4)
            val pinned=sim.xyz.size-3*Cloth.W
            val start=sim.xyz.copyOf()
            fun hemY()=(0 until Cloth.W).map { sim.xyz[it*3+1] }.average()
            fun hemX()=(0 until Cloth.W).map { sim.xyz[it*3] }.average()
            val y=hemY()
            repeat(35) { sim.step() }
            assertTrue(hemY()<y)
            val x=hemX()
            repeat(35) { sim.step(900.0) }
            assertTrue(hemX()>x+.1)
            repeat(100) { sim.step() }
            assertTrue(sim.xyz.all { it.isFinite() && abs(it)<300 })
            for(i in 0..2) assertEquals(start[pinned+i],sim.xyz[pinned+i],1e-7)
            for(i in 0 until Cloth.W*Cloth.H) assertTrue(sim.clearance(i)>.43)
        }
    }
    @Test fun preservedPrintAndBackground() {
        val px=IntArray(10000){-1}
        for(y in 20..79) for(x in 20..79) px[y*100+x]=0xff111111.toInt()
        px[5050]=-1
        val cut=cutSolid(px,100,100)
        assertEquals(0,cut[0])
        assertEquals(-1,cut[5050])
        val band=seamWeights(cut,100,100,7)
        assertEquals(0,band[0])
        assertEquals(255,band[2020])
        assertEquals(0,band[5050])
    }
    @Test fun garmentEase() {
        assertTrue(advice(100.0,95.0).contains("偏紧"))
        assertTrue(advice(100.0,120.0).contains("叠穿"))
    }
}
