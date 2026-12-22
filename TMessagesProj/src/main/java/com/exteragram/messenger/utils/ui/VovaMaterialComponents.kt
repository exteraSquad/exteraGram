package com.exteragram.messenger.utils.ui

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.slider.Slider
import org.telegram.messenger.AndroidUtilities

object VovaMaterialComponents {
    @JvmStatic
    fun button(context: Context, label: CharSequence, onClick: ((View) -> Unit)? = null): MaterialButton =
        MaterialButton(context).apply {
            text = label
            isAllCaps = false
            onClick?.let { setOnClickListener(it) }
        }

    @JvmStatic
    fun buttonWithIcon(context: Context, label: CharSequence, iconName: String, onClick: ((View) -> Unit)? = null): MaterialButton =
        button(context, label, onClick).apply {
            icon = VovaMaterialSymbols.drawable(context, iconName)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            iconPadding = AndroidUtilities.dp(8f)
        }

    @JvmStatic
    fun textButton(context: Context, label: CharSequence, onClick: ((View) -> Unit)? = null): MaterialButton =
        MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            isAllCaps = false
            onClick?.let { setOnClickListener(it) }
        }

    @JvmStatic
    fun chip(context: Context, label: CharSequence, checked: Boolean = false): Chip =
        Chip(context).apply {
            text = label
            isCheckable = true
            isChecked = checked
            isClickable = true
        }

    @JvmStatic
    fun switch(context: Context, label: CharSequence, checked: Boolean = false, onChange: ((Boolean) -> Unit)? = null): MaterialSwitch =
        MaterialSwitch(context).apply {
            text = label
            isChecked = checked
            onChange?.let { listener -> setOnCheckedChangeListener { _, value -> listener(value) } }
        }

    @JvmStatic
    fun slider(context: Context, from: Float, to: Float, value: Float, step: Float = 0f): Slider =
        Slider(context).apply {
            valueFrom = from
            valueTo = to
            stepSize = step
            this.value = value.coerceIn(from, to)
        }

    @JvmStatic
    fun linearProgress(context: Context, indeterminate: Boolean = true): LinearProgressIndicator =
        LinearProgressIndicator(context).apply {
            isIndeterminate = indeterminate
        }

    @JvmStatic
    fun circularProgress(context: Context, indeterminate: Boolean = true): CircularProgressIndicator =
        CircularProgressIndicator(context).apply {
            isIndeterminate = indeterminate
        }

    @JvmStatic
    fun card(context: Context): MaterialCardView =
        MaterialCardView(context).apply {
            radius = context.resources.displayMetrics.density * 28f
            cardElevation = 0f
            strokeWidth = 0
            setCardBackgroundColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainer, Color.TRANSPARENT))
            useCompatPadding = false
        }

    @JvmStatic
    fun confirm(context: Context, title: CharSequence, message: CharSequence, positive: CharSequence, onConfirm: () -> Unit) {
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(positive) { _, _ -> onConfirm() }
            .show()
    }

    @JvmStatic
    fun labeledSection(context: Context, title: CharSequence): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val label = TextView(context).apply {
                text = title
                textSize = 14f
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY))
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(16, 8, 16, 8)
            }
            addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
}
