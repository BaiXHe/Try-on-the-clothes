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
    private fun modelIn(v:View):android.view.TextureView? {
        if(v is android.view.TextureView)return v
        if(v is ViewGroup)for(i in 0 until v.childCount)modelIn(v.getChildAt(i))?.let{return it}
        return null
    }
    private fun waitForFrame(scenario:ActivityScenario<FitActivity>){
        val deadline=android.os.SystemClock.elapsedRealtime()+45000
        while(android.os.SystemClock.elapsedRealtime()<deadline){
            var rendered=false
            scenario.onActivity { a->
                val labels=labels(a.window.decorView)
                check(labels.none{it.isShown && it.text.startsWith("模型加载失败")})
                val root=a.findViewById<ViewGroup>(android.R.id.content)
                val model=modelIn(root)
                if(model!=null && model.isAvailable && labels.none{it.isShown && it.text.startsWith("正在加载")}){
                    val image=model.getBitmap(80,120)
                    if(image!=null){
                        val bg=image.getPixel(1,1)
                        rendered=(16..105).count{image.getPixel(40,it)!=bg}>12
                        image.recycle()
                    }
                }
            }
            if(rendered)return
            Thread.sleep(350)
        }
        fail("No visible mannequin after 45 seconds")
    }
    @Test fun offlineEditor(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("io.github.baixhe.tryon.look42",ctx.packageName)
        assertEquals(PackageManager.PERMISSION_DENIED,ctx.checkSelfPermission(android.Manifest.permission.INTERNET))
        ctx.assets.open("form.mhb").use { assertTrue(it.available()>0) }
        ActivityScenario.launch(FitActivity::class.java).use { scenario->
            waitForFrame(scenario)
            android.util.Log.i("TryCheck","Mannequin drawn")
            scenario.onActivity { a->
                val buttons=labels(a.window.decorView)
                assertFalse(buttons.any{ it.text.toString().contains("试衣") })
                val edit=buttons.single{it.text.toString()=="尺寸"}
                assertTrue(edit.performClick())
                assertEquals("收起",edit.text.toString())
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { a->
                val edit=labels(a.window.decorView).single{it.text.toString()=="收起"}
                assertTrue(edit.performClick())
                assertEquals("尺寸",edit.text.toString())
            }
        }
    }
}
