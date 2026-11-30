package com.o11a1.videotest;

import android.content.Context;
import android.view.HapticFeedbackConstants;
import android.widget.FrameLayout;

/** Shared side-lying toggle used by the activity and every dialog. */
final class SideLyingToggle {
    private SideLyingToggle() {}

    static void toggle(Context context, FrameLayout host) {
        boolean next = !SideLyingMode.enabled(context);
        SideLyingMode.setEnabled(context, next);
        if (host != null) {
            host.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            SideLyingToast.show(context, host, next);
        }
    }
}
