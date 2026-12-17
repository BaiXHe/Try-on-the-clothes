package io.github.baixhe.tryon

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

class TapeGuideTest {
    private val raw=File("src/main/assets/form.mhb").readBytes()
    private val engine=TapeEngine(raw)
    private val m=preset()
    private val pair=setOf("arm","upper","lower","wrist","thigh","calf","ankle")
    private val linear=setOf("height","shoulder","arm","inside","foot","chestDepth","waistDepth","hipDepth")
    private fun checkGuide(g:TapeGuide){
        assertEquals(g.key,if(g.key in pair)2 else 1,g.traces.size)
        assertEquals(g.key,g.key !in linear,g.ring)
        for(trace in g.traces){
            assertTrue(g.key,trace.all{it.x.isFinite() && it.y.isFinite() && it.z.isFinite()})
            if(g.ring){
                assertTrue(g.key,trace.size>5)
                assertEquals(trace.first(),trace.last())
            }else assertEquals(2,trace.size)
            val length=trace.zipWithNext().sumOf{(a,b)->hypot(hypot(a.x-b.x,a.y-b.y),a.z-b.z)}
            assertTrue(g.key,length>.035)
        }
    }
    @Test fun defaultAndLimits(){
        val unchanged=BodyModel.deform(raw,m)
        val original=unchanged.clone()
        for(f in measures){
            val g=engine.apply(unchanged,m,m,f.key)
            checkGuide(g)
            assertFalse(g.changed)
            val r=Draft(m).range(f)
            for(n in listOf(r.first,r.last)){
                val current=m+(f.key to n/10.0)
                val mesh=BodyModel.deform(raw,current)
                checkGuide(engine.apply(mesh,current,m,f.key))
            }
        }
        assertArrayEquals(original,unchanged)
    }
    @Test fun onlyTintChanges(){
        val b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val color=b.getInt(4)+b.getInt(24)
        val end=color+b.getInt(12)*12
        val dir=File("build/examples").apply{mkdirs()}
        for(f in measures){
            val current=m+(f.key to if(f in depths)22.0 else f.male+4.0)
            val mesh=BodyModel.deform(raw,current)
            val copy=mesh.clone()
            val guide=engine.apply(mesh,current,m,f.key)
            assertTrue(f.key,guide.changed)
            assertFalse(f.key,mesh.contentEquals(copy))
            mesh.copyInto(copy,color,color,end)
            assertArrayEquals(copy,mesh)
            checkGuide(guide)
            File(dir,f.key+".glb").writeBytes(mesh)
            File(dir,f.key+".csv").writeText(guide.traces.joinToString("\n"){path->
                path.joinToString(" "){p->"${p.x},${p.y},${p.z}"}
            })
        }
    }
    @Test fun onlySelectedField(){
        val current=m+("waist" to 82.0)
        val a=BodyModel.deform(raw,current)
        val b=a.clone()
        assertFalse(engine.apply(a,current,m,"chest").changed)
        assertTrue(engine.apply(a,current,m,"waist").changed)
        assertFalse(engine.apply(b,current,current,"waist").changed)
        assertArrayEquals(BodyModel.deform(raw,current),b)
    }
    @Test fun heightHasFixedScaleAndFloor(){
        fun project(h:Double):Projection {
            val g=TapeGuide("height",emptyList(),true,1.733)
            return Projection(500,680,StudioFrame.forGuide(h,500.0/680,1.0,.5,g),0.0)
        }
        val a=project(1.55)
        val b=project(1.90)
        val foot=Anchor(0.0,0.0,0.0)
        assertEquals(a.y(foot),b.y(foot),.001f)
        assertTrue(a.y(foot.copy(y=1.55))-b.y(foot.copy(y=1.90))>90)
    }
    @Test fun torsoTapeLength(){
        for(key in listOf("chest","waist","hip")){
            val g=engine.apply(BodyModel.deform(raw,m),m,m,key)
            val cm=g.traces.single().zipWithNext().sumOf{(a,b)->hypot(a.x-b.x,a.z-b.z)}*100
            assertEquals(key,m.getValue(key),cm,.35)
        }
    }
    @Test fun projection(){
        val frame=StudioFrame.fit(1.75,1.0,2.0,.5)
        val right=Anchor(.1,.875,0.0)
        val front=Anchor(0.0,.875,.1)
        val a=Projection(800,800,frame,0.0)
        val b=Projection(800,800,frame,PI/2)
        assertEquals(400f,a.x(front),.001f)
        assertEquals(400f,b.x(right),.001f)
        assertEquals(800f,a.x(right)+b.x(front),.001f)
        assertTrue(Projection(800,800,frame.measurement(true),0.0).y(front)>a.y(front))
    }
}
