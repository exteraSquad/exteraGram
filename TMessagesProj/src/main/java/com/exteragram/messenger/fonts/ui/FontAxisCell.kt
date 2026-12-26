/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.exteragram.messenger.fonts.CustomFonts
import com.exteragram.messenger.utils.ui.SliderHapticsHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AnimatedTextView
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.SeekBarView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.UniversalRecyclerView
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
internal class FontAxisCell(
    context: Context,
    private val resourcesProvider: Theme.ResourcesProvider?,
) : FrameLayout(context), Theme.Colorable {

    class Data(
        val tag: String,
        val title: CharSequence,
        val values: FloatArray,
        var index: Int,
        val defaultIndex: Int,
        val suffix: String = "",
        val onChanged: (Int, Float) -> Unit,
    ) {
        fun format(value: Float): String = CustomFonts.formatAxisValue(value) + suffix

        fun sameAs(other: Data): Boolean =
            tag == other.tag && TextUtils.equals(title, other.title) &&
                index == other.index && defaultIndex == other.defaultIndex &&
                suffix == other.suffix && values.contentEquals(other.values)
    }

    private val titleRow = LinearLayout(context)
    private val titleView = TextView(context)
    private val valueView = AnimatedTextView(context, false, true, true)
    private val resetButton = ImageView(context)
    private val minView = TextView(context)
    private val maxView = TextView(context)
    private val haptics = SliderHapticsHelper()
    private val seekBarView: SeekBarView
    private val exclusionRects = listOf(Rect(), Rect())

    private var boundTag: String? = null
    private var boundData: Data? = null
    private var currentIndex = 0
    private var needDivider = false
    private var dragging = false
    private var resetShown = false
    private var resetProgress = 0f
    private var resetAnimator: ValueAnimator? = null

    init {
        setWillNotDraw(false)
        val rtl = LocaleController.isRTL
        val start = if (rtl) Gravity.RIGHT else Gravity.LEFT
        val end = if (rtl) Gravity.LEFT else Gravity.RIGHT

        valueView.setAnimationProperties(.45f, 0, 180, CubicBezierInterpolator.EASE_OUT_QUINT)
        valueView.setAllowCancel(true)
        valueView.setTextSize(dp(14f).toFloat())
        valueView.setTypeface(AndroidUtilities.bold())
        valueView.setGravity(end)
        addView(valueView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 22f, Gravity.TOP, SIDE_PADDING, 11f, SIDE_PADDING, 0f))

        titleRow.orientation = LinearLayout.HORIZONTAL
        titleRow.gravity = start or Gravity.CENTER_VERTICAL

        titleView.gravity = start
        titleView.includeFontPadding = false
        titleView.isSingleLine = true
        titleView.ellipsize = TextUtils.TruncateAt.END
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
        titleView.typeface = AndroidUtilities.regular()

        resetButton.setImageResource(R.drawable.msg_reset)
        resetButton.scaleType = ImageView.ScaleType.FIT_CENTER
        val iconPad = dp(8f)
        resetButton.setPadding(iconPad, iconPad, iconPad, iconPad)
        resetButton.contentDescription = LocaleController.getString(R.string.Reset)
        resetButton.setOnClickListener { resetToDefault() }
        resetButton.isEnabled = false
        resetButton.isClickable = false
        applyResetProgress(0f)

        val titleLp = LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL)
        val resetLp = LayoutHelper.createLinear(RESET_SIZE, RESET_SIZE, Gravity.CENTER_VERTICAL)
        if (rtl) {
            titleRow.addView(resetButton, resetLp)
            titleRow.addView(titleView, titleLp)
        } else {
            titleRow.addView(titleView, titleLp)
            titleRow.addView(resetButton, resetLp)
        }
        addView(
            titleRow,
            LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, RESET_SIZE.toFloat(), start or Gravity.TOP,
                if (rtl) VALUE_RESERVE else SIDE_PADDING, 5f, if (rtl) SIDE_PADDING else VALUE_RESERVE, 0f
            )
        )

        seekBarView = object : SeekBarView(context, resourcesProvider) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                haptics.onTouchEvent(event)
                return super.dispatchTouchEvent(event)
            }
        }
        seekBarView.setReportChanges(true)
        seekBarView.setDelegate(object : SeekBarView.SeekBarViewDelegate {
            override fun onSeekBarPressed(pressed: Boolean) {
                dragging = pressed
                if (!pressed) {
                    val data = boundData ?: return
                    updateReset(currentIndex != data.defaultIndex, true)
                }
            }

            override fun onSeekBarDrag(stop: Boolean, progress: Float) {
                val data = boundData ?: return
                val maxIndex = data.values.lastIndex
                if (maxIndex <= 0) return
                val index = (progress * maxIndex).roundToInt().coerceIn(0, maxIndex)
                if (index != currentIndex) {
                    haptics.onDrag(seekBarView, progress, maxIndex, true, stop)
                    currentIndex = index
                    data.index = index
                    val value = data.values[index]
                    valueView.cancelAnimation()
                    valueView.setText(data.format(value), true)
                    if (index != data.defaultIndex) {
                        updateReset(true, true)
                    } else if (stop || !dragging) {
                        updateReset(false, true)
                    }
                    data.onChanged(index, value)
                } else if (stop) {
                    updateReset(currentIndex != data.defaultIndex, true)
                }
            }

            override fun getStepsCount(): Int = boundData?.values?.lastIndex ?: 0

            override fun needVisuallyDivideSteps(): Boolean = false
        })
        addView(seekBarView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 38f, Gravity.TOP, 6f, 34f, 6f, 0f))

        minView.gravity = Gravity.LEFT
        minView.includeFontPadding = false
        minView.isSingleLine = true
        minView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
        minView.typeface = AndroidUtilities.regular()
        addView(minView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.LEFT or Gravity.TOP, SIDE_PADDING, 68f, SIDE_PADDING, 0f))

        maxView.gravity = Gravity.RIGHT
        maxView.includeFontPadding = false
        maxView.isSingleLine = true
        maxView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
        maxView.typeface = AndroidUtilities.regular()
        addView(maxView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.RIGHT or Gravity.TOP, SIDE_PADDING, 68f, SIDE_PADDING, 0f))

        updateColors()
    }

    override fun updateColors() {
        titleView.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText))
        valueView.setTextColor(color(Theme.key_windowBackgroundWhiteValueText))
        resetButton.colorFilter = PorterDuffColorFilter(color(Theme.key_windowBackgroundWhiteValueText), PorterDuff.Mode.SRC_IN)
        resetButton.background = Theme.createSelectorDrawable(color(Theme.key_listSelector), Theme.RIPPLE_MASK_CIRCLE_20DP, dp(16f))
        minView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText))
        maxView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText))
        seekBarView.invalidate()
    }

    fun set(data: Data, divider: Boolean) {
        if (data.values.isEmpty()) return
        val animate = boundTag == data.tag && isAttachedToWindow
        boundTag = data.tag
        boundData = data
        needDivider = divider
        dragging = false
        val maxIndex = data.values.lastIndex
        currentIndex = data.index.coerceIn(0, maxOf(0, maxIndex))
        data.index = currentIndex
        titleView.text = data.title
        minView.text = data.format(data.values.first())
        maxView.text = data.format(data.values.last())
        valueView.cancelAnimation()
        valueView.setText(data.format(data.values[currentIndex]), animate)
        val progress = if (maxIndex > 0) currentIndex.toFloat() / maxIndex else 0f
        seekBarView.setProgress(progress, animate)
        updateReset(currentIndex != data.defaultIndex, animate)
        invalidate()
    }

    private fun resetToDefault() {
        val data = boundData ?: return
        val maxIndex = data.values.lastIndex
        if (maxIndex < 0) return
        val defIndex = data.defaultIndex.coerceIn(0, maxIndex)
        if (currentIndex == defIndex) return
        currentIndex = defIndex
        data.index = defIndex
        val value = data.values[defIndex]
        valueView.cancelAnimation()
        valueView.setText(data.format(value), true)
        seekBarView.setProgress(if (maxIndex > 0) defIndex.toFloat() / maxIndex else 0f, true)
        updateReset(false, true)
        AndroidUtilities.vibrateCursor(resetButton)
        data.onChanged(defIndex, value)
    }

    private fun updateReset(shown: Boolean, animated: Boolean) {
        if (resetShown == shown && (animated || resetAnimator == null)) {
            if (!animated) applyResetProgress(if (shown) 1f else 0f)
            return
        }
        resetShown = shown
        resetButton.isEnabled = shown
        resetButton.isClickable = shown
        resetAnimator?.cancel()
        resetAnimator = null
        val target = if (shown) 1f else 0f
        if (!animated) {
            applyResetProgress(target)
            return
        }
        resetAnimator = ValueAnimator.ofFloat(resetProgress, target).apply {
            duration = 180
            interpolator = CubicBezierInterpolator.EASE_OUT_QUINT
            addUpdateListener { applyResetProgress(it.animatedValue as Float) }
            start()
        }
    }

    private fun applyResetProgress(progress: Float) {
        resetProgress = progress
        resetButton.alpha = progress
        val scale = AndroidUtilities.lerp(0.6f, 1f, progress)
        resetButton.scaleX = scale
        resetButton.scaleY = scale
        resetButton.visibility = if (progress > 0f) VISIBLE else INVISIBLE
    }

    override fun onDetachedFromWindow() {
        dragging = false
        resetAnimator?.cancel()
        resetAnimator = null
        applyResetProgress(if (resetShown) 1f else 0f)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        titleView.maxWidth = maxOf(0, width - dp(SIDE_PADDING + VALUE_RESERVE + RESET_SIZE))
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dp(HEIGHT), MeasureSpec.EXACTLY)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val edge = dp(80f)
            exclusionRects[0].set(0, 0, edge, measuredHeight)
            exclusionRects[1].set(measuredWidth - edge, 0, measuredWidth, measuredHeight)
            systemGestureExclusionRects = exclusionRects
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (!needDivider) return
        val inset = dp(SIDE_PADDING).toFloat()
        val y = measuredHeight - 1f
        if (LocaleController.isRTL) {
            canvas.drawLine(0f, y, measuredWidth - inset, y, Theme.dividerPaint)
        } else {
            canvas.drawLine(inset, y, measuredWidth.toFloat(), y, Theme.dividerPaint)
        }
    }

    private fun color(key: Int) = Theme.getColor(key, resourcesProvider)

    class Factory : UItem.UItemFactory<FontAxisCell>() {

        override fun createView(
            context: Context,
            listView: RecyclerListView?,
            currentAccount: Int,
            classGuid: Int,
            resourcesProvider: Theme.ResourcesProvider?,
        ): FontAxisCell = FontAxisCell(context, resourcesProvider)

        override fun bindView(
            view: View,
            item: UItem,
            divider: Boolean,
            adapter: UniversalAdapter?,
            listView: UniversalRecyclerView?,
        ) {
            (view as FontAxisCell).set(item.object2 as Data, divider)
        }

        override fun isClickable(): Boolean = false

        override fun equals(a: UItem, b: UItem): Boolean = a.id == b.id

        override fun contentsEquals(a: UItem, b: UItem): Boolean =
            a.id == b.id && (a.object2 as Data).sameAs(b.object2 as Data)

        companion object {
            init {
                setup(Factory())
            }

            fun of(id: Int, data: Data): UItem =
                UItem.ofFactory(Factory::class.java).apply {
                    this.id = id
                    object2 = data
                }
        }
    }

    private companion object {
        const val HEIGHT = 90f
        const val SIDE_PADDING = 21f
        const val VALUE_RESERVE = 78f
        const val RESET_SIZE = 34
    }
}
