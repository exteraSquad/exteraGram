/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.material;

import android.animation.ValueAnimator;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;

/**
 * Motion blur of a scrolling list: while the content moves fast it is blurred along the scroll
 * axis, the faster the stronger, and it sharpens again as the list slows down. Slow scrolling
 * stays sharp. Only the list's own layer is blurred, toolbars and everything around stay crisp.
 * <p>
 * Uses {@link RenderEffect}, so it works on Android 12 and newer; elsewhere it does nothing.
 */
public final class ScrollMotionBlur {

    /** Per-frame movement below this stays sharp, in dp. */
    private static final float DEAD_ZONE_DP = 2.5f;
    /** Blur radius per dp of movement per frame above the dead zone. */
    private static final float GAIN = 0.35f;
    private static final float MAX_RADIUS_DP = 8f;
    /** Weight of the newest frame in the smoothed speed. */
    private static final float SMOOTHING = 0.25f;
    /** Radius changes smaller than this (px) are not applied, to spare effect updates. */
    private static final float MIN_RADIUS_CHANGE_PX = 0.5f;

    private final View view;
    private boolean enabled = true;

    private float accumulatedX, accumulatedY;
    private float smoothX, smoothY;
    private float appliedX, appliedY;
    private boolean frameScheduled;

    private final Runnable frame = this::onFrame;

    public ScrollMotionBlur(View view) {
        this.view = view;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            reset();
        }
    }

    private boolean isActive() {
        return enabled
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && Material3ExpressiveUi.isEnabled()
                && SharedConfig.getDevicePerformanceClass() != SharedConfig.PERFORMANCE_CLASS_LOW
                && ValueAnimator.areAnimatorsEnabled();
    }

    public void onScrolled(int dx, int dy) {
        if (dx == 0 && dy == 0 || !isActive()) {
            return;
        }
        accumulatedX += dx;
        accumulatedY += dy;
        if (!frameScheduled) {
            frameScheduled = true;
            view.postOnAnimation(frame);
        }
    }

    private void onFrame() {
        frameScheduled = false;
        if (!isActive()) {
            reset();
            return;
        }
        final float density = AndroidUtilities.density;
        smoothX += (Math.abs(accumulatedX) / density - smoothX) * SMOOTHING;
        smoothY += (Math.abs(accumulatedY) / density - smoothY) * SMOOTHING;
        accumulatedX = 0;
        accumulatedY = 0;

        final float radiusX = radiusFor(smoothX);
        final float radiusY = radiusFor(smoothY);
        if (Math.abs(radiusX - appliedX) >= MIN_RADIUS_CHANGE_PX || Math.abs(radiusY - appliedY) >= MIN_RADIUS_CHANGE_PX
                || (radiusX == 0 && appliedX != 0) || (radiusY == 0 && appliedY != 0)) {
            apply(radiusX, radiusY);
        }

        if (smoothX < 0.1f && smoothY < 0.1f) {
            smoothX = smoothY = 0;
            apply(0, 0);
            return;
        }
        frameScheduled = true;
        view.postOnAnimation(frame);
    }

    private static float radiusFor(float speedDp) {
        final float radiusDp = Math.max(0f, Math.min(MAX_RADIUS_DP, (speedDp - DEAD_ZONE_DP) * GAIN));
        return radiusDp * AndroidUtilities.density;
    }

    private void apply(float radiusX, float radiusY) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        appliedX = radiusX;
        appliedY = radiusY;
        setEffect(radiusX, radiusY);
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private void setEffect(float radiusX, float radiusY) {
        if (radiusX < MIN_RADIUS_CHANGE_PX && radiusY < MIN_RADIUS_CHANGE_PX) {
            view.setRenderEffect(null);
        } else {
            view.setRenderEffect(RenderEffect.createBlurEffect(Math.max(radiusX, 0.01f), Math.max(radiusY, 0.01f), Shader.TileMode.DECAL));
        }
    }

    public void reset() {
        if (frameScheduled) {
            view.removeCallbacks(frame);
            frameScheduled = false;
        }
        accumulatedX = accumulatedY = 0;
        smoothX = smoothY = 0;
        if (appliedX != 0 || appliedY != 0) {
            apply(0, 0);
        }
    }
}
