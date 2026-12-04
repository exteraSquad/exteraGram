/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.material;

import android.graphics.Canvas;
import android.view.View;

import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;

import java.util.HashMap;

/**
 * Expressive "appear on scroll" for list items: an item that scrolls into view comes in from the
 * edge it entered through, fading in and growing from a smaller size, settled by a bouncy spring.
 * Items that appear without scrolling (opening a screen, new data) are not animated.
 * <p>
 * The transform is applied to the canvas while the child is drawn, the child's own properties
 * (translation, scale, alpha) are never touched, so item animators and swipes keep working.
 */
public final class ScrollItemAppearAnimator {

    private static final float SHIFT_DP = 72f;
    private static final float START_SCALE = 0.82f;
    private static final float SPRING_DAMPING = 0.62f;
    private static final float SPRING_STIFFNESS = 300f;

    private final RecyclerView list;
    private final HashMap<View, Entry> entries = new HashMap<>();
    private boolean enabled = true;
    private boolean lastScrollVertical;
    private int lastDy;

    private static final class Entry {
        float progress;
        float direction;
        SpringAnimation spring;
    }

    public ScrollItemAppearAnimator(RecyclerView list) {
        this.list = list;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            cancelAll();
        }
    }

    private boolean isActive() {
        return enabled
                && Material3ExpressiveUi.isEnabled()
                && SharedConfig.getDevicePerformanceClass() != SharedConfig.PERFORMANCE_CLASS_LOW;
    }

    public void onScrolled(int dx, int dy) {
        if (dy != 0) {
            lastDy = dy;
            lastScrollVertical = true;
        } else if (dx != 0) {
            lastScrollVertical = false;
        }
    }

    public void onChildAttached(View child) {
        if (child == null || !lastScrollVertical || list.getScrollState() == RecyclerView.SCROLL_STATE_IDLE || !isActive()) {
            return;
        }
        final Entry previous = entries.remove(child);
        if (previous != null) {
            previous.spring.cancel();
        }
        final Entry entry = new Entry();
        // scrolling down brings items in from the bottom edge, scrolling up from the top one
        entry.direction = lastDy >= 0 ? 1f : -1f;
        entry.spring = Material3Tokens.createSpring(SPRING_DAMPING, SPRING_STIFFNESS, Material3Tokens.MIN_VISIBLE_CHANGE, value -> {
            entry.progress = value;
            list.invalidate();
        });
        entry.spring.addEndListener((animation, canceled, value, velocity) -> {
            if (entries.get(child) == entry) {
                entries.remove(child);
            }
            list.invalidate();
        });
        entries.put(child, entry);
        Material3Tokens.animate(entry.spring, 0f, 1f);
    }

    public void onChildDetached(View child) {
        final Entry entry = entries.remove(child);
        if (entry != null) {
            entry.spring.cancel();
        }
    }

    public void cancelAll() {
        if (entries.isEmpty()) {
            return;
        }
        final Entry[] all = entries.values().toArray(new Entry[0]);
        entries.clear();
        for (Entry entry : all) {
            entry.spring.cancel();
        }
        list.invalidate();
    }

    /**
     * Applies the appear transform before the child is drawn.
     *
     * @return the save count to restore after drawing, or -1 if the child is not animating
     */
    public int beforeDrawChild(Canvas canvas, View child) {
        if (entries.isEmpty()) {
            return -1;
        }
        final Entry entry = entries.get(child);
        if (entry == null) {
            return -1;
        }
        final float t = entry.progress;
        final float alpha = Math.max(0f, Math.min(1f, t * 1.25f));
        final float shift = (1f - t) * AndroidUtilities.dp(SHIFT_DP) * entry.direction;
        final float scale = START_SCALE + (1f - START_SCALE) * t;
        final float top = child.getY();
        final float bottom = top + child.getHeight();
        final float centerX = child.getX() + child.getWidth() / 2f;
        final float centerY = (top + bottom) / 2f + shift;

        final int saveCount;
        if (alpha < 1f) {
            final float pad = child.getHeight() * 0.1f + Math.abs(shift);
            saveCount = canvas.saveLayerAlpha(0, top - pad, list.getWidth(), bottom + pad, (int) (alpha * 255));
        } else {
            saveCount = canvas.save();
        }
        canvas.translate(0, shift);
        canvas.scale(scale, scale, centerX, centerY - shift);
        return saveCount;
    }
}
