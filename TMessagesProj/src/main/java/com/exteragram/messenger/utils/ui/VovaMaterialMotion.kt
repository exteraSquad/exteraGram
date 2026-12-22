package com.exteragram.messenger.utils.ui

import android.view.View
import android.content.Context
import org.telegram.messenger.ApplicationLoader
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

object VovaMaterialMotion {
    private const val EXPRESSIVE_FAST_SPATIAL_STIFFNESS = 800f
    private const val EXPRESSIVE_FAST_SPATIAL_DAMPING = 0.6f
    private const val EXPRESSIVE_DEFAULT_SPATIAL_STIFFNESS = 380f
    private const val EXPRESSIVE_DEFAULT_SPATIAL_DAMPING = 0.8f
    private const val EXPRESSIVE_SLOW_SPATIAL_STIFFNESS = 200f
    private const val EXPRESSIVE_SLOW_SPATIAL_DAMPING = 0.8f

    private const val STANDARD_FAST_SPATIAL_STIFFNESS = 1400f
    private const val STANDARD_FAST_SPATIAL_DAMPING = 0.9f
    private const val STANDARD_DEFAULT_SPATIAL_STIFFNESS = 700f
    private const val STANDARD_DEFAULT_SPATIAL_DAMPING = 0.9f
    private const val STANDARD_SLOW_SPATIAL_STIFFNESS = 300f
    private const val STANDARD_SLOW_SPATIAL_DAMPING = 0.9f

    private const val FAST_EFFECTS_STIFFNESS = 3800f
    private const val DEFAULT_EFFECTS_STIFFNESS = 1600f
    private const val SLOW_EFFECTS_STIFFNESS = 800f

    enum class Speed { FAST, DEFAULT, SLOW }
    enum class Scheme { EXPRESSIVE, STANDARD }

    private const val PREFERENCES = "VovaGramAppearance"
    private const val KEY_MOTION_SCHEME = "material_motion_scheme"

    @JvmStatic
    fun currentScheme(): Scheme {
        val value = try {
            ApplicationLoader.applicationContext
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getString(KEY_MOTION_SCHEME, Scheme.EXPRESSIVE.name)
        } catch (_: Exception) {
            Scheme.EXPRESSIVE.name
        }
        return runCatching { Scheme.valueOf(value ?: Scheme.EXPRESSIVE.name) }.getOrDefault(Scheme.EXPRESSIVE)
    }

    @JvmStatic
    fun setScheme(scheme: Scheme) {
        try {
            ApplicationLoader.applicationContext
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MOTION_SCHEME, scheme.name)
                .apply()
        } catch (_: Exception) {
        }
    }

    @JvmStatic
    fun selectionFeedback(view: View) {
        view.scaleX = 0.94f
        view.scaleY = 0.94f
        val scheme = currentScheme()
        animateSpatial(view, DynamicAnimation.SCALE_X, 1f, scheme, Speed.FAST)
        animateSpatial(view, DynamicAnimation.SCALE_Y, 1f, scheme, Speed.FAST)
    }

    @JvmStatic
    fun standardSettle(view: View) {
        animateSpatial(view, DynamicAnimation.SCALE_X, 1f, Scheme.STANDARD, Speed.DEFAULT)
        animateSpatial(view, DynamicAnimation.SCALE_Y, 1f, Scheme.STANDARD, Speed.DEFAULT)
    }

    @JvmStatic
    fun animateSpatial(
        view: View,
        property: DynamicAnimation.ViewProperty,
        target: Float,
        scheme: Scheme = Scheme.EXPRESSIVE,
        speed: Speed = Speed.DEFAULT
    ) {
        val token = spatialToken(scheme, speed)
        spring(view, property, target, token.first, token.second)
    }

    @JvmStatic
    fun animateEffect(view: View, property: DynamicAnimation.ViewProperty, target: Float, speed: Speed = Speed.FAST) {
        val stiffness = when (speed) {
            Speed.FAST -> FAST_EFFECTS_STIFFNESS
            Speed.DEFAULT -> DEFAULT_EFFECTS_STIFFNESS
            Speed.SLOW -> SLOW_EFFECTS_STIFFNESS
        }
        spring(view, property, target, stiffness, 1f)
    }

    private fun spatialToken(scheme: Scheme, speed: Speed): Pair<Float, Float> {
        return when (scheme) {
            Scheme.EXPRESSIVE -> when (speed) {
                Speed.FAST -> EXPRESSIVE_FAST_SPATIAL_STIFFNESS to EXPRESSIVE_FAST_SPATIAL_DAMPING
                Speed.DEFAULT -> EXPRESSIVE_DEFAULT_SPATIAL_STIFFNESS to EXPRESSIVE_DEFAULT_SPATIAL_DAMPING
                Speed.SLOW -> EXPRESSIVE_SLOW_SPATIAL_STIFFNESS to EXPRESSIVE_SLOW_SPATIAL_DAMPING
            }
            Scheme.STANDARD -> when (speed) {
                Speed.FAST -> STANDARD_FAST_SPATIAL_STIFFNESS to STANDARD_FAST_SPATIAL_DAMPING
                Speed.DEFAULT -> STANDARD_DEFAULT_SPATIAL_STIFFNESS to STANDARD_DEFAULT_SPATIAL_DAMPING
                Speed.SLOW -> STANDARD_SLOW_SPATIAL_STIFFNESS to STANDARD_SLOW_SPATIAL_DAMPING
            }
        }
    }

    private fun spring(
        view: View,
        property: DynamicAnimation.ViewProperty,
        target: Float,
        stiffness: Float,
        dampingRatio: Float
    ) {
        SpringAnimation(view, property).apply {
            spring = SpringForce(target).apply {
                this.stiffness = stiffness
                this.dampingRatio = dampingRatio
            }
            start()
        }
    }
}
