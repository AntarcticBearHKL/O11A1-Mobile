package com.o11a1.videotest;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/** Recognizes a two-finger double tap or a still two-finger long press. */
final class MultiFingerGesture {
    interface Listener {
        void onTwoFingerGesture();
    }

    private static final long LONG_PRESS_MS = 550;
    private static final long MAX_TAP_MS = 350;
    private static final long DOUBLE_TAP_WINDOW_MS = 520;

    private final int slop;
    private final int swipeThreshold;
    private final Listener listener;
    private Runnable onTwoFingerSwipeUp;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float[] startX = new float[10];
    private final float[] startY = new float[10];
    private final Runnable longPressRunnable;

    private boolean tracking;
    private boolean active;
    private boolean triggered;
    private boolean swallowing;
    private boolean cancelChildPending;
    private boolean invalid;
    private boolean moved;
    private int maxPointers;
    private long twoFingerDownAt;
    private long lastTapAt;

    MultiFingerGesture(Context context, Listener listener) {
        this.listener = listener;
        slop = ViewConfiguration.get(context).getScaledTouchSlop() * 2;
        swipeThreshold = Math.round(
            48f * context.getResources().getDisplayMetrics().density);
        longPressRunnable = () -> {
            if (!active || triggered) return;
            triggered = true;
            lastTapAt = 0;
            if (listener != null) listener.onTwoFingerGesture();
        };
    }

    /**
     * Feeds one event to the detector. Returns true while a two-finger gesture
     * is active; the caller should cancel the child touch so the gesture cannot
     * open a card underneath. A quick double tap or a still hold both trigger.
     */
    boolean onTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                reset();
                tracking = true;
                maxPointers = 1;
                recordStarts(event);
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!tracking) return false;
                maxPointers = Math.max(maxPointers, event.getPointerCount());
                if (event.getPointerCount() > 2) {
                    invalid = true;
                    cancelHold();
                    return swallowing;
                }
                recordStarts(event);
                if (event.getPointerCount() == 2) {
                    swallowing = true;
                    cancelChildPending = true;
                    if (!triggered) {
                        active = true;
                        twoFingerDownAt = event.getEventTime();
                        handler.removeCallbacks(longPressRunnable);
                        handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
                    }
                    return true;
                }
                return swallowing;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return false;
                if (event.getPointerCount() > 2) {
                    invalid = true;
                    cancelHold();
                } else if (swallowing) {
                    int pointers = Math.min(event.getPointerCount(), 10);
                    if (!triggered && !invalid && pointers == 2) {
                        float up = ((startY[0] - event.getY(0))
                            + (startY[1] - event.getY(1))) / 2f;
                        float sideways = (Math.abs(event.getX(0) - startX[0])
                            + Math.abs(event.getX(1) - startX[1])) / 2f;
                        if (up > swipeThreshold && up > sideways * 1.2f) {
                            triggered = true;
                            cancelHold();
                            lastTapAt = 0;
                            if (onTwoFingerSwipeUp != null) onTwoFingerSwipeUp.run();
                        }
                    }
                    for (int i = 0; i < pointers; i += 1) {
                        if (Math.abs(event.getX(i) - startX[i]) > slop
                            || Math.abs(event.getY(i) - startY[i]) > slop) {
                            moved = true;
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
                handler.removeCallbacks(longPressRunnable);
                boolean consumed = swallowing;
                long now = event.getEventTime();
                boolean tap = !triggered && !invalid && !moved
                    && maxPointers == 2 && twoFingerDownAt > 0
                    && now - twoFingerDownAt <= MAX_TAP_MS;
                if (tap) {
                    if (lastTapAt > 0 && now - lastTapAt <= DOUBLE_TAP_WINDOW_MS) {
                        lastTapAt = 0;
                        if (listener != null) listener.onTwoFingerGesture();
                    } else {
                        lastTapAt = now;
                    }
                } else if (!triggered) {
                    lastTapAt = 0;
                }
                reset();
                return consumed;
            case MotionEvent.ACTION_CANCEL:
                lastTapAt = 0;
                reset();
                break;
            default:
                break;
        }
        return false;
    }

    void setOnTwoFingerSwipeUp(Runnable value) {
        onTwoFingerSwipeUp = value;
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
        invalid = false;
        moved = false;
        maxPointers = 0;
        twoFingerDownAt = 0;
    }

    private void recordStarts(MotionEvent event) {
        int pointers = Math.min(event.getPointerCount(), 10);
        for (int i = 0; i < pointers; i += 1) {
            startX[i] = event.getX(i);
            startY[i] = event.getY(i);
        }
    }
}
