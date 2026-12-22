package com.exteragram.messenger.utils.ui

import android.view.View
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

object VovaMaterialMotion {
    @JvmStatic
    fun selectionFeedback(view: View) {
        view.scaleX = 0.94f
        view.scaleY = 0.94f
        val springX = SpringAnimation(view, DynamicAnimation.SCALE_X)
        val springY = SpringAnimation(view, DynamicAnimation.SCALE_Y)
        springX.spring = SpringForce(1f)
            .setStiffness(420f)
            .setDampingRatio(0.62f)
        springY.spring = SpringForce(1f)
            .setStiffness(420f)
            .setDampingRatio(0.62f)
        springX.start()
        springY.start()
    }

    @JvmStatic
    fun standardSettle(view: View) {
        val springX = SpringAnimation(view, DynamicAnimation.SCALE_X)
        val springY = SpringAnimation(view, DynamicAnimation.SCALE_Y)
        springX.spring = SpringForce(1f)
            .setStiffness(800f)
            .setDampingRatio(1f)
        springY.spring = SpringForce(1f)
            .setStiffness(800f)
            .setDampingRatio(1f)
        springX.start()
        springY.start()
    }
}
