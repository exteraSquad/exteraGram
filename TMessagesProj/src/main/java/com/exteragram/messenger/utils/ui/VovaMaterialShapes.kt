@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.exteragram.messenger.utils.ui

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.material3.MaterialShapes
import androidx.graphics.shapes.toPath
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.R

object VovaMaterialShapes {
    private const val PREFERENCES = "VovaGramAppearance"
    private const val KEY_AVATAR_SHAPE = "material_avatar_shape"
    private const val KEY_FAB_SHAPE = "material_fab_shape"
    private const val DEFAULT_SHAPE = "Circle"

    private val names = arrayOf(
        "Circle", "Square", "Slanted", "Arch", "Fan", "Arrow", "SemiCircle",
        "Oval", "Pill", "Triangle", "Diamond", "ClamShell", "Pentagon", "Gem",
        "Sunny", "VerySunny", "Cookie4Sided", "Cookie6Sided", "Cookie7Sided",
        "Cookie9Sided", "Cookie12Sided", "Ghostish", "Clover4Leaf", "Clover8Leaf",
        "Burst", "SoftBurst", "Boom", "SoftBoom", "Flower", "Puffy",
        "PuffyDiamond", "PixelCircle", "PixelTriangle", "Bun", "Heart"
    )

    @Volatile
    private var cachedSelection: String? = null

    @Volatile
    private var cachedFabSelection: String? = null

    private val polygonPaths = ConcurrentHashMap<String, Path>()

    @JvmStatic
    fun shapeNames(): Array<String> = names.copyOf()

    @JvmStatic
    fun selectedShapeName(): String {
        cachedSelection?.let { return it }
        val value = try {
            ApplicationLoader.applicationContext
                .getSharedPreferences(PREFERENCES, android.content.Context.MODE_PRIVATE)
                .getString(KEY_AVATAR_SHAPE, DEFAULT_SHAPE) ?: DEFAULT_SHAPE
        } catch (_: Exception) {
            DEFAULT_SHAPE
        }
        val selected = if (names.contains(value)) value else DEFAULT_SHAPE
        cachedSelection = selected
        return selected
    }

    @JvmStatic
    fun setSelectedShape(name: String) {
        val selected = if (names.contains(name)) name else DEFAULT_SHAPE
        cachedSelection = selected
        try {
            ApplicationLoader.applicationContext
                .getSharedPreferences(PREFERENCES, android.content.Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_AVATAR_SHAPE, selected)
                .apply()
        } catch (_: Exception) {
        }
    }

    @JvmStatic
    fun selectedFabShapeName(): String {
        cachedFabSelection?.let { return it }
        val value = try {
            ApplicationLoader.applicationContext
                .getSharedPreferences(PREFERENCES, android.content.Context.MODE_PRIVATE)
                .getString(KEY_FAB_SHAPE, DEFAULT_SHAPE) ?: DEFAULT_SHAPE
        } catch (_: Exception) {
            DEFAULT_SHAPE
        }
        val selected = if (names.contains(value)) value else DEFAULT_SHAPE
        cachedFabSelection = selected
        return selected
    }

    @JvmStatic
    fun setSelectedFabShape(name: String) {
        val selected = if (names.contains(name)) name else DEFAULT_SHAPE
        cachedFabSelection = selected
        try {
            ApplicationLoader.applicationContext
                .getSharedPreferences(PREFERENCES, android.content.Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_FAB_SHAPE, selected)
                .apply()
        } catch (_: Exception) {
        }
    }


    @JvmStatic
    fun displayName(name: String): String {
        val resource = when (name) {
            "Circle" -> R.string.VovaShapeCircle
            "Square" -> R.string.VovaShapeSquare
            "Slanted" -> R.string.VovaShapeSlanted
            "Arch" -> R.string.VovaShapeArch
            "Fan" -> R.string.VovaShapeFan
            "Arrow" -> R.string.VovaShapeArrow
            "SemiCircle" -> R.string.VovaShapeSemiCircle
            "Oval" -> R.string.VovaShapeOval
            "Pill" -> R.string.VovaShapePill
            "Triangle" -> R.string.VovaShapeTriangle
            "Diamond" -> R.string.VovaShapeDiamond
            "ClamShell" -> R.string.VovaShapeClamShell
            "Pentagon" -> R.string.VovaShapePentagon
            "Gem" -> R.string.VovaShapeGem
            "Sunny" -> R.string.VovaShapeSunny
            "VerySunny" -> R.string.VovaShapeVerySunny
            "Cookie4Sided" -> R.string.VovaShapeCookie4Sided
            "Cookie6Sided" -> R.string.VovaShapeCookie6Sided
            "Cookie7Sided" -> R.string.VovaShapeCookie7Sided
            "Cookie9Sided" -> R.string.VovaShapeCookie9Sided
            "Cookie12Sided" -> R.string.VovaShapeCookie12Sided
            "Ghostish" -> R.string.VovaShapeGhostish
            "Clover4Leaf" -> R.string.VovaShapeClover4Leaf
            "Clover8Leaf" -> R.string.VovaShapeClover8Leaf
            "Burst" -> R.string.VovaShapeBurst
            "SoftBurst" -> R.string.VovaShapeSoftBurst
            "Boom" -> R.string.VovaShapeBoom
            "SoftBoom" -> R.string.VovaShapeSoftBoom
            "Flower" -> R.string.VovaShapeFlower
            "Puffy" -> R.string.VovaShapePuffy
            "PuffyDiamond" -> R.string.VovaShapePuffyDiamond
            "PixelCircle" -> R.string.VovaShapePixelCircle
            "PixelTriangle" -> R.string.VovaShapePixelTriangle
            "Bun" -> R.string.VovaShapeBun
            "Heart" -> R.string.VovaShapeHeart
            else -> 0
        }
        if (resource == 0) return name
        return try {
            ApplicationLoader.applicationContext.getString(resource)
        } catch (_: Exception) {
            name
        }
    }

    @JvmStatic
    fun selectedShapeDisplayName(): String = displayName(selectedShapeName())

    @JvmStatic
    fun selectedFabShapeDisplayName(): String = displayName(selectedFabShapeName())

    @JvmStatic
    fun androidPathForAvatar(left: Float, top: Float, width: Float, height: Float): Path =
        androidPathForShape(selectedShapeName(), left, top, width, height)

    @JvmStatic
    fun androidPathForFab(left: Float, top: Float, width: Float, height: Float): Path =
        androidPathForShape(selectedFabShapeName(), left, top, width, height)

    @JvmStatic
    fun androidPathForShape(name: String, left: Float, top: Float, width: Float, height: Float): Path {
        val rawPath = polygonPaths[name] ?: synchronized(polygonPaths) {
            polygonPaths[name] ?: polygon(name).toPath().also { polygonPaths[name] = it }
        }
        val path = Path(rawPath)
        val source = RectF()
        path.computeBounds(source, true)
        val target = RectF(left, top, left + width, top + height)
        if (!source.isEmpty && !target.isEmpty) {
            val matrix = Matrix()
            matrix.setRectToRect(source, target, Matrix.ScaleToFit.CENTER)
            path.transform(matrix)
        }
        return path
    }

    private fun polygon(name: String) = when (name) {
        "Square" -> MaterialShapes.Square
        "Slanted" -> MaterialShapes.Slanted
        "Arch" -> MaterialShapes.Arch
        "Fan" -> MaterialShapes.Fan
        "Arrow" -> MaterialShapes.Arrow
        "SemiCircle" -> MaterialShapes.SemiCircle
        "Oval" -> MaterialShapes.Oval
        "Pill" -> MaterialShapes.Pill
        "Triangle" -> MaterialShapes.Triangle
        "Diamond" -> MaterialShapes.Diamond
        "ClamShell" -> MaterialShapes.ClamShell
        "Pentagon" -> MaterialShapes.Pentagon
        "Gem" -> MaterialShapes.Gem
        "Sunny" -> MaterialShapes.Sunny
        "VerySunny" -> MaterialShapes.VerySunny
        "Cookie4Sided" -> MaterialShapes.Cookie4Sided
        "Cookie6Sided" -> MaterialShapes.Cookie6Sided
        "Cookie7Sided" -> MaterialShapes.Cookie7Sided
        "Cookie9Sided" -> MaterialShapes.Cookie9Sided
        "Cookie12Sided" -> MaterialShapes.Cookie12Sided
        "Ghostish" -> MaterialShapes.Ghostish
        "Clover4Leaf" -> MaterialShapes.Clover4Leaf
        "Clover8Leaf" -> MaterialShapes.Clover8Leaf
        "Burst" -> MaterialShapes.Burst
        "SoftBurst" -> MaterialShapes.SoftBurst
        "Boom" -> MaterialShapes.Boom
        "SoftBoom" -> MaterialShapes.SoftBoom
        "Flower" -> MaterialShapes.Flower
        "Puffy" -> MaterialShapes.Puffy
        "PuffyDiamond" -> MaterialShapes.PuffyDiamond
        "PixelCircle" -> MaterialShapes.PixelCircle
        "PixelTriangle" -> MaterialShapes.PixelTriangle
        "Bun" -> MaterialShapes.Bun
        "Heart" -> MaterialShapes.Heart
        else -> MaterialShapes.Circle
    }
}
