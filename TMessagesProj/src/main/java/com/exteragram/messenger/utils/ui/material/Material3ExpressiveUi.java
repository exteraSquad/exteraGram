/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.material;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RoundRectShape;
import android.view.View;

import androidx.dynamicanimation.animation.SpringAnimation;

import com.exteragram.messenger.ExteraConfig;

/**
 * Shape tokens of the Material 3 Expressive preset.
 * Every getter takes the value the component uses without the preset and returns it unchanged
 * while the preset is off, so call sites stay a one-line change.
 */
public final class Material3ExpressiveUi {

    private Material3ExpressiveUi() {
    }

    public static boolean isEnabled() {
        return ExteraConfig.getMaterial3Expressive();
    }

    /** Corner radius of dialogs: the extra-large M3 shape (28dp). */
    public static int getDialogRadiusDp(int fallbackDp) {
        return isEnabled() ? ExteraConfig.M3E_DIALOG_RADIUS_DP : fallbackDp;
    }

    /** Dialog title size: the M3 "headline small" type role (24sp). */
    public static int getDialogTitleSizeDp(int fallbackDp) {
        return isEnabled() ? 24 : fallbackDp;
    }

    /** How much of the corner radius a pressed button keeps: pills turn into rounded squares. */
    public static final float PRESSED_CORNER_FRACTION = 0.45f;

    /**
     * Expressive "shape morph" on press: while the view is pressed the corners of its round-rect
     * background shrink, and spring back with a slight bounce when it is released.
     * Works with backgrounds made by {@code Theme.createRoundRectDrawable}; others are left alone.
     */
    public static final class PressShapeMorph {

        private final View view;
        private final SpringAnimation spring;
        private float radius;
        private float progress;
        private boolean pressed;

        public PressShapeMorph(View view) {
            this.view = view;
            this.spring = Material3Tokens.createSpring(
                    Material3Tokens.FAST_SPATIAL_DAMPING,
                    Material3Tokens.FAST_SPATIAL_STIFFNESS,
                    Material3Tokens.MIN_VISIBLE_CHANGE,
                    value -> {
                        progress = value;
                        applyRadius();
                    }
            );
        }

        /** The radius of the background when not pressed, in pixels. */
        public void setRadius(float radius) {
            this.radius = radius;
            if (progress != 0f) {
                applyRadius();
            }
        }

        /** Call from {@code drawableStateChanged()}. */
        public void onStateChanged() {
            final boolean nowPressed = view.isPressed() && view.isEnabled() && isEnabled();
            if (nowPressed == pressed) {
                return;
            }
            pressed = nowPressed;
            Material3Tokens.animate(spring, progress, nowPressed ? 1f : 0f);
        }

        private void applyRadius() {
            final Drawable background = view.getBackground();
            if (!(background instanceof ShapeDrawable)) {
                return;
            }
            final float pressedRadius = radius * PRESSED_CORNER_FRACTION;
            final float r = Math.max(0f, radius + (pressedRadius - radius) * progress);
            ((ShapeDrawable) background).setShape(new RoundRectShape(new float[]{r, r, r, r, r, r, r, r}, null, null));
            background.invalidateSelf();
        }
    }
}
