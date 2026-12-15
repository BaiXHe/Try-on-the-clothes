package io.github.baixhe.tryon

import android.graphics.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ActivityScenario
import org.junit.Test
import org.junit.Assert.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DeviceCheck {
    @Test fun localRenderAndInference() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("io.github.baixhe.tryon.lite",ctx.packageName)
        assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,
            ctx.checkSelfPermission(android.Manifest.permission.INTERNET))
        val img=Bitmap.createBitmap(512,640,Bitmap.Config.ARGB_8888)
        img.eraseColor(Color.LTGRAY)
        val top=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888)
        Canvas(top).drawRoundRect(RectF(20f,8f,236f,245f),18f,18f,Paint().apply { color=Color.BLUE })
        val points=listOf(XY(150f,150f),XY(362f,150f),XY(170f,450f),XY(342f,450f))
        val start=System.nanoTime()
        val result=fuse(ctx,img,top,points,1f,1.2f)
        val time=(System.nanoTime()-start)/1000000
        val quick=dress(img,top,points,1f,1.2f)
        assertEquals(Color.LTGRAY,result.getPixel(0,0))
        assertEquals(Color.BLUE,result.getPixel(256,300))
        assertFalse(result.sameAs(quick))
        android.util.Log.i("TryCheck","Android inference ms=$time")
        ActivityScenario.launch(FitActivity::class.java).use { scenario->
            var frame:Bitmap?=null
            val latch=CountDownLatch(1)
            scenario.onActivity { activity->
                val preview=activity.findViewById<Preview>(android.R.id.custom)
                preview.wear(Fabric.COTTON,2.4,null)
                preview.postDelayed({ preview.capture { frame=it; latch.countDown() } },1500)
            }
            assertTrue(latch.await(45,TimeUnit.SECONDS))
            val shot=requireNotNull(frame)
            assertNotEquals(shot.getPixel(1,1),shot.getPixel(shot.width/2,shot.height/2))
        }
    }
}
