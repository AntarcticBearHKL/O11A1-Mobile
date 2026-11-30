package com.o11a1.videotest;

import android.app.Dialog;
import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;

/** Dialog that also recognizes the global two-finger side-lying shortcut. */
final class SideLyingDialog extends Dialog {
    private final MultiFingerDoubleTap gesture;

    SideLyingDialog(Context context) {
        super(context);
        gesture = new MultiFingerDoubleTap(context, this::toggle);
    }

    SideLyingDialog(Context context, int themeResId) {
        super(context, themeResId);
        gesture = new MultiFingerDoubleTap(context, this::toggle);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        gesture.onTouch(event);
        return super.dispatchTouchEvent(event);
    }

    private void toggle() {
        if (getWindow() == null) return;
        if (getWindow().getDecorView() instanceof FrameLayout) {
            SideLyingToggle.toggle(getContext(),
                (FrameLayout) getWindow().getDecorView());
        }
    }
}
