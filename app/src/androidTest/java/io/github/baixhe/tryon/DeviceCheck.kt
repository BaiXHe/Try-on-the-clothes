package io.github.baixhe.tryon

import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class DeviceCheck {
    private fun labels(v:View):List<TextView>{
        if(v is TextView)return listOf(v)
        if(v !is ViewGroup)return emptyList()
        return (0 until v.childCount).flatMap {labels(v.getChildAt(it))}
    }
    @Test fun offlineEditor(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("io.github.baixhe.tryon.look42",ctx.packageName)
        assertEquals(PackageManager.PERMISSION_DENIED,ctx.checkSelfPermission(android.Manifest.permission.INTERNET))
        ctx.assets.open("form.mhb").use { assertTrue(it.available()>0) }
        ActivityScenario.launch(FitActivity::class.java).use { scenario->
            scenario.onActivity { a->
                val buttons=labels(a.window.decorView)
                assertFalse(buttons.any{ it.text.toString().contains("试衣") })
                val edit=buttons.single{it.text.toString()=="尺寸"}
                assertTrue(edit.performClick())
                assertEquals("收起",edit.text.toString())
                assertTrue(edit.performClick())
                assertEquals("尺寸",edit.text.toString())
            }
        }
    }
}
