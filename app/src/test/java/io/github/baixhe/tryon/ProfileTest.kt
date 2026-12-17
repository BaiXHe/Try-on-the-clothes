package io.github.baixhe.tryon

import org.junit.Assert.*
import org.junit.Test

class ProfileTest {
    private val custom=preset()+mapOf("height" to 178.5,"chestDepth" to 21.3,"waistDepth" to 20.0,"hipDepth" to 22.5)
    private fun profile(m:Map<String,Double>)=profileDefaults(m.entries.joinToString("\n"){it.key+"="+it.value}.byteInputStream())
    @Test fun initialResetAndCancel(){
        val start=profile(custom)
        assertEquals(custom,start)
        assertEquals(start,readSaved(start){_,v->v})
        val saved=readSaved(start){k,v->if(k=="height")1790 else v}
        val draft=Draft(saved,start)
        assertEquals(179.0,draft.values.getValue("height"),.001)
        draft.restore()
        assertEquals(start,draft.values)
        draft.cancel()
        assertEquals(saved,draft.values)
        draft.restore();draft.commit()
        assertEquals(custom,draft.original)
    }
    @Test fun incompleteOrImpossible(){
        assertEquals(preset(),profile(custom-"head"))
        assertEquals(preset(),profile(custom+("head" to Double.NaN)))
        assertEquals(preset(),profile(custom+("hipDepth" to 54.0)))
    }
}
