package com.o11a1.videotest;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/** Recognizes a still two-finger long press without consuming the first touch. */
final class MultiFingerLongPress {
    interface Listener {
        void onTwoFingerLongPress();
    }

    private static final long LONG_PRESS_MS = 550;

    private final int slop;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float[] startX = new float[10];
    private final float[] startY = new float[10];

    private boolean tracking;
    private boolean active;
    private boolean triggered;
    private boolean swallowing;
    private boolean cancelChildPending;

    private final Runnable longPressRunnable;

    MultiFingerLongPress(Context context, Listener listener) {
        this.listener = listener;
        slop = ViewConfiguration.get(context).getScaledTouchSlop() * 2;
        longPressRunnable = () -> {
            if (!active || triggered) return;
            triggered = true;
            if (listener != null) listener.onTwoFingerLongPress();
        };
    }

    /**
     * Feeds one event to the detector. Returns true while a two-finger gesture
     * is active; the caller should cancel the child touch so a quick two-finger
     * tap cannot open a card, and only a still hold toggles the mode.
     */
    boolean onTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                reset();
                tracking = true;
                recordStarts(event);
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!tracking) return false;
                if (event.getPointerCount() > 2) {
                    cancelHold();
                    return swallowing;
                }
                recordStarts(event);
                if (event.getPointerCount() == 2) {
                    swallowing = true;
                    cancelChildPending = true;
                    if (!triggered) {
                        active = true;
                        handler.removeCallbacks(longPressRunnable);
                        handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
                    }
                    return true;
                }
                return swallowing;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return false;
                if (event.getPointerCount() > 2) {
                    cancelHold();
                } else if (active) {
                    int pointers = Math.min(event.getPointerCount(), 10);
                    for (int i = 0; i < pointers; i += 1) {
                        if (Math.abs(event.getX(i) - startX[i]) > slop
                            || Math.abs(event.getY(i) - startY[i]) > slop) {
                            cancelHold();
                            break;
                        }
                    }
                }
                return swallowing;
            case MotionEvent.ACTION_POINTER_UP:
                cancelHold();
                return swallowing;
            case MotionEvent.ACTION_UP:
                if (!tracking) return false;
                boolean consumed = swallowing;
                reset();
                return consumed;
            case MotionEvent.ACTION_CANCEL:
                reset();
                break;
            default:
                break;
        }
        return false;
    }

    /** True while a two-finger gesture should suppress the single-tap action. */
    boolean isSuppressingTap() {
        return swallowing;
    }

    /** True once, on the event that first establishes the two-finger gesture. */
    boolean takeCancelRequest() {
        boolean value = cancelChildPending;
        cancelChildPending = false;
        return value;
    }

    private void cancelHold() {
        handler.removeCallbacks(longPressRunnable);
        active = false;
    }

    private void reset() {
        handler.removeCallbacks(longPressRunnable);
        tracking = false;
        active = false;
        triggered = false;
        swallowing = false;
        cancelChildPending = false;
    }

    private void recordStarts(MotionEvent event) {
        int pointers = Math.min(event.getPointerCount(), 10);
        for (int i = 0; i < pointers; i += 1) {
            startX[i] = event.getX(i);
            startY[i] = event.getY(i);
        }
    }
}
