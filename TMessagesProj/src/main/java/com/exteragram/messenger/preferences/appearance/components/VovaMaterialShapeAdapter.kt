package com.exteragram.messenger.preferences.appearance.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.TextView
import com.exteragram.messenger.utils.ui.VovaMaterialShapes
import com.exteragram.messenger.utils.ui.VovaMaterialSymbols
import com.google.android.material.color.MaterialColors
import com.google.android.material.R as MaterialR
import org.telegram.messenger.AndroidUtilities

class VovaMaterialShapeAdapter(
    private val context: Context,
    private val shapes: Array<String>,
    private val selectedShape: String
) : BaseAdapter() {
    override fun getCount(): Int = shapes.size

    override fun getItem(position: Int): String = shapes[position]

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val shape = shapes[position]
        val selected = shape == selectedShape
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = AndroidUtilities.dp(64f)
            setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(8f), AndroidUtilities.dp(20f), AndroidUtilities.dp(8f))
            setBackgroundColor(
                if (selected) MaterialColors.getColor(context, MaterialR.attr.colorSecondaryContainer, 0xFFE7E0EC.toInt())
                else MaterialColors.getColor(context, MaterialR.attr.colorSurface, Color.TRANSPARENT)
            )
        }
        val preview = ShapePreview(context, shape, selected)
        row.addView(preview, LinearLayout.LayoutParams(AndroidUtilities.dp(44f), AndroidUtilities.dp(44f)))
        val label = TextView(context).apply {
            text = VovaMaterialShapes.displayName(shape)
            textSize = 16f
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(
                if (selected) MaterialColors.getColor(context, MaterialR.attr.colorOnSecondaryContainer, Color.BLACK)
                else MaterialColors.getColor(context, MaterialR.attr.colorOnSurface, Color.BLACK)
            )
            setPadding(AndroidUtilities.dp(18f), 0, 0, 0)
        }
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        if (selected) row.addView(VovaMaterialSymbols.image(context, "done", "Selected"), LinearLayout.LayoutParams(AndroidUtilities.dp(24f), AndroidUtilities.dp(24f)))
        return row
    }

    private class ShapePreview(
        context: Context,
        private val shapeName: String,
        selected: Boolean
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (selected) {
                MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4.toInt())
            } else {
                MaterialColors.getColor(context, MaterialR.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val side = minOf(width, height) * 0.76f
            val left = (width - side) / 2f
            val top = (height - side) / 2f
            canvas.drawPath(VovaMaterialShapes.androidPathForShape(shapeName, left, top, side, side), paint)
        }
    }
}
