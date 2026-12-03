/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.predictiveback;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.ui.Components.AnimationProperties;
import org.telegram.ui.Components.AttachSheetDialog;
import org.telegram.ui.Components.CubicBezierInterpolator;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

public final class PredictiveBackSheetHelper {

    private static final float SHEET_TRAVEL = 0.15f;
    private static final long DIM_RESTORE_DURATION = 250;

    private final AttachSheetDialog sheet;
    private final IntSupplier dimAlpha;
    private final BooleanSupplier closesSheet;
    private final Runnable takeSheet;
    private final Runnable returnSheet;

    @Nullable
    private OnBackInvokedDispatcher dispatcher;
    @Nullable
    private OnBackAnimationCallback callback;
    private boolean registered;
    private boolean inProgress;
    private boolean moving;
    private float startTranslation;
    @Nullable
    private ObjectAnimator dimAnimation;

    public PredictiveBackSheetHelper(@NonNull AttachSheetDialog sheet, @NonNull IntSupplier dimAlpha, @NonNull BooleanSupplier closesSheet,
                                     @NonNull Runnable takeSheet, @NonNull Runnable returnSheet) {
        this.sheet = sheet;
        this.dimAlpha = dimAlpha;
        this.closesSheet = closesSheet;
        this.takeSheet = takeSheet;
        this.returnSheet = returnSheet;
    }

    public void attach() {
        if (callback != null || !PredictiveBackAnimationHelper.isEnabled()) {
            return;
        }
        final Window window = sheet.getWindow();
        if (window == null) {
            return;
        }
        dispatcher = window.getOnBackInvokedDispatcher();
        callback = createCallback();
        update();
    }

    public void detach() {
        if (Build.VERSION.SDK_INT >= 34 && registered && dispatcher != null && callback != null) {
            dispatcher.unregisterOnBackInvokedCallback(callback);
        }
        registered = false;
        callback = null;
        dispatcher = null;
        inProgress = false;
        moving = false;
        cancelDimAnimation();
    }

    public void update() {
        if (Build.VERSION.SDK_INT < 34 || dispatcher == null || callback == null) {
            return;
        }
        final boolean register = !sheet.isKeyboardVisible();
        if (registered == register) {
            return;
        }
        if (register) {
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback);
        } else {
            dispatcher.unregisterOnBackInvokedCallback(callback);
            if (inProgress) {
                callback.onBackCancelled();
            }
        }
        registered = register;
    }

    public boolean isInProgress() {
        return inProgress;
    }

    @RequiresApi(34)
    private OnBackAnimationCallback createCallback() {
        return new OnBackAnimationCallback() {
            @Override
            public void onBackStarted(@NonNull BackEvent backEvent) {
                cancelTouch();
                inProgress = true;
                moving = sheet.getContainerView() != null && !sheet.isDismissed() && closesSheet.getAsBoolean();
                if (moving) {
                    cancelDimAnimation();
                    takeSheet.run();
                    startTranslation = sheet.getContainerView().getTranslationY();
                }
            }

            @Override
            public void onBackProgressed(@NonNull BackEvent backEvent) {
                final View view = sheet.getContainerView();
                if (!moving || view == null || sheet.isDismissed()) {
                    return;
                }
                final float progress = backEvent.getProgress();
                view.setTranslationY(startTranslation + view.getMeasuredHeight() * progress * SHEET_TRAVEL);
                sheet.getBackDrawable().setAlpha((int) (dimAlpha.getAsInt() * (1f - progress)));
            }

            @SuppressWarnings("deprecation")
            @Override
            public void onBackInvoked() {
                final boolean moved = moving;
                inProgress = false;
                moving = false;
                sheet.onBackPressed();
                if (moved && !sheet.isDismissed()) {
                    restoreSheet();
                }
            }

            @Override
            public void onBackCancelled() {
                final boolean moved = moving;
                inProgress = false;
                moving = false;
                if (moved && !sheet.isDismissed()) {
                    restoreSheet();
                }
            }
        };
    }

    private void cancelTouch() {
        final MotionEvent cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        sheet.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    private void restoreSheet() {
        returnSheet.run();
        cancelDimAnimation();
        final ObjectAnimator animation = ObjectAnimator.ofInt(sheet.getBackDrawable(), AnimationProperties.COLOR_DRAWABLE_ALPHA, dimAlpha.getAsInt());
        animation.setDuration(DIM_RESTORE_DURATION);
        animation.setInterpolator(CubicBezierInterpolator.DEFAULT);
        animation.addUpdateListener(a -> {
            if (sheet.isDismissed()) {
                cancelDimAnimation();
            }
        });
        animation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                if (dimAnimation == a) {
                    dimAnimation = null;
                }
            }
        });
        dimAnimation = animation;
        animation.start();
    }

    private void cancelDimAnimation() {
        if (dimAnimation != null) {
            final ObjectAnimator animation = dimAnimation;
            dimAnimation = null;
            animation.cancel();
        }
    }
}
