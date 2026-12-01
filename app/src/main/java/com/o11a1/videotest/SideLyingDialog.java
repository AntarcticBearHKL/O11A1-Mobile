package com.o11a1.videotest;

import android.app.Dialog;
import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;

/** Dialog that also recognizes the global two-finger long-press shortcut. */
final class SideLyingDialog extends Dialog {
    private final MultiFingerLongPress gesture;

    SideLyingDialog(Context context) {
        super(context);
        gesture = new MultiFingerLongPress(context, this::toggle);
    }

    SideLyingDialog(Context context, int themeResId) {
        super(context, themeResId);
        gesture = new MultiFingerLongPress(context, this::toggle);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        boolean swallow = gesture.onTouch(event);
        if (swallow) {
            if (gesture.takeCancelRequest()) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
            }
            return true;
        }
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
