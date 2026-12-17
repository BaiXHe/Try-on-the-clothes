package io.github.baixhe.tryon

import kotlin.math.*

internal object Life {
    fun weights(seconds:Double,height:Double,enabled:Boolean,out:FloatArray){
        if(!enabled){out.fill(0f);return}
        val phase=seconds*1.44+.26*sin(seconds*.39)
        out[0]=((.5-.5*cos(phase)).pow(1.32)*height/1.75).toFloat()
        out[1]=0f // This morph slot is intentionally empty in the faceless model.
        out[2]=((.56*sin(.71*seconds)+.32*sin(1.19*seconds+.64)) * height/1.75).toFloat()
    }
}
