package io.github.baixhe.tryon

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.security.MessageDigest

class AssetTest {
    private val raw=File("src/main/assets/form.mhb").readBytes()
    @Test fun preservedModel(){
        val a=BodyModel.deform(raw,preset())
        val hash=MessageDigest.getInstance("SHA-256").digest(a).joinToString(""){"%02x".format(it)}
        assertEquals("b78c7d6f6c01bb94b31741dfd69ba9c5a2fc9ab073aa2e6cb60569d9b17e67f1",hash)
        File("build").mkdirs()
        File("build/default.glb").writeBytes(a)
    }
    @Test fun everyDimensionMovesMesh(){
        val ref=BodyModel.deform(raw,preset())
        assertEquals(measures.toSet(),groups.flatten().toSet())
        for((i,f) in measures.withIndex()){
            val d=Draft(preset())
            val r=d.range(f)
            assertNull(d.change(f,if(f in depths)22.0 else f.male+1.0))
            assertTrue(d.dirty)
            val model=BodyModel.deform(raw,d.values)
            assertFalse(f.key,model.contentEquals(ref))
            File("build").mkdirs()
            File("build/changed$i.glb").writeBytes(model)
            d.cancel()
            assertEquals(preset(),d.values)
            for(n in listOf(r.first,r.last))assertNull(f.key,d.change(f,n/10.0))
        }
    }
    @Test fun localDraft(){
        val d=Draft(readSaved{_,v->v})
        val height=measures.first()
        assertNotNull(d.change(height,99.0))
        assertNotNull(d.change(height,Double.NaN))
        assertNull(d.change(height,177.45))
        d.commit()
        d.restore();d.cancel()
        assertEquals(177.5,d.values.getValue("height"),1e-6)
        val saved=readSaved{k,v->if(k=="height")1775 else v}
        assertEquals(d.values,saved)
        assertEquals(preset(),readSaved{k,v->if(k=="height")9999 else v})
        assertNotNull(d.change(depths[0],1.0))
        assertNull(d.change(depths[0],23.0))
        assertNull(d.change(depths[0],0.0))
    }
    @Test fun liveAndStill(){
        val w=FloatArray(3)
        repeat(400){
            Life.weights(it*.06,1.733,true,w)
            assertTrue(w[0] in 0f..1f && w[1]==0f && w[2] in -1f..1f)
        }
        Life.weights(.33,1.733,false,w)
        assertTrue(w.all {it==0f})
    }
}
