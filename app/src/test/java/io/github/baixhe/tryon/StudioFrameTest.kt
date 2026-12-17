package io.github.baixhe.tryon
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
class StudioFrameTest {
    @Test fun consistentScale(){
        for(a in listOf(.39,.55,.88,1.6))for(h in listOf(1.4,1.75,2.1)){
            val f=StudioFrame.fit(h,a,1.0,.5)
            assertTrue(f.halfHeight>=.55*h)
            assertTrue(f.halfHeight*a>=h*.225)
            assertEquals(.5*h,f.focus,1e-6)
            val t=StudioFrame.fit(h,a,2.0,.65)
            assertTrue(t.halfHeight*a>=.194*h)
            assertEquals(0.0,t.pitch,1e-8)
        }
    }
    @Test fun zoomAnchorAndLimits(){
        for(aspect in listOf(.38,.62,.94,1.4)){
            var prev=1e9
            for(i in 10..60){
                val f=StudioFrame.fit(1.0,aspect,i/10.0,.5)
                assertTrue(f.halfHeight<=prev+1e-8)
                prev=f.halfHeight
            }
            val top=StudioFrame.drag(aspect,6.0,.5,6.0,.5,8.0)
            val bottom=StudioFrame.drag(aspect,6.0,.5,6.0,.5,-8.0)
            assertEquals(1.021,top+prev,1e-6)
            assertEquals(-.021,bottom-prev,1e-6)
            assertEquals(.5,StudioFrame.drag(aspect,6.0,top,1.0,.1,.2),1e-6)
            val c=StudioFrame.drag(aspect,3.0,.5,5.0,.26,.09)
            val a=StudioFrame.fit(1.0,aspect,3.0,.5)
            val b=StudioFrame.fit(1.0,aspect,5.0,c)
            assertEquals(a.focus+.48*a.halfHeight,b.focus+.30*b.halfHeight,1e-6)
        }
    }
}
