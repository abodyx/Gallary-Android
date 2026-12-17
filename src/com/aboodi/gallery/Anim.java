package com.aboodi.gallery;

import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/** Shared, lightweight One UI-style motion helpers. */
public final class Anim {
    private Anim() {}

    public static void press(View v) {
        if (v == null) return;
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().cancel();
                    view.animate().scaleX(0.965f).scaleY(0.965f).alpha(0.88f)
                            .setDuration(95).setInterpolator(new DecelerateInterpolator()).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_POINTER_UP:
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(190).setInterpolator(new OvershootInterpolator(1.15f)).start();
                    break;
            }
            // Keep click/long-click handling with the view itself.
            return false;
        });
    }

    public static void rise(View v, int index) {
        if (v == null) return;
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(24f);
        v.animate().alpha(1f).translationY(0f)
                .setStartDelay(Math.min(Math.max(index, 0), 8) * 38L)
                .setDuration(280)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    public static void enter(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(12f);
        v.animate().alpha(1f).translationY(0f).setDuration(230)
                .setInterpolator(new DecelerateInterpolator()).start();
    }
}
