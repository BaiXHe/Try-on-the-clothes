package io.github.baixhe.tryon

import kotlin.math.*

/** Orthographic frame measured in metres. */
internal class StudioFrame(val halfHeight:Double, val focus:Double, val pitch:Double) {
    // A slight overhead angle separates the front and rear arcs even on zoom.
    fun measurement(ring:Boolean)=if(ring)StudioFrame(halfHeight,focus,.16) else this
    companion object {
        // Keep a fixed 210 cm ruler when editing height. The camera must
        // not zoom out by exactly as much as the model grows.
        fun forGuide(h:Double,aspect:Double,zoom:Double,center:Double,guide:TapeGuide?):StudioFrame{
            val reference=if(guide?.key=="height")2.10 else h
            return fit(reference,aspect,zoom,center).measurement(guide?.ring==true)
        }
        // Keep the model point under the fingers in place during a pinch.
        // Positive dy moves the model down on screen, revealing higher regions.
        fun drag(aspect:Double,zoom:Double,center:Double,next:Double,pivot:Double,dy:Double):Double{
            val before=fit(1.0,aspect,zoom,center)
            val after=fit(1.0,aspect,next,center)
            val focus=before.focus+(before.halfHeight-after.halfHeight)*(1-2*pivot)+2*dy*after.halfHeight
            return fit(1.0,aspect,next,focus).focus
        }
        fun fit(stature:Double,aspect:Double,zoom:Double,center:Double):StudioFrame {
            val torso=(zoom-1).coerceIn(0.0,1.0)
            val span=max(1.115/zoom, (.452-.062*torso)/(aspect*max(1.0,zoom/2.0)))
            val focus=if(zoom<=1.0) .5 else center.coerceIn(min(.5,span/2-.021),max(.5,1.021-span/2))
            return StudioFrame(stature*span*.5,focus*stature,.070*(1-torso))
        }
    }
}
