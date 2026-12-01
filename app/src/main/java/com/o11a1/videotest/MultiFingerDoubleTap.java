package com.o11a1.videotest;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/** Recognizes a two-finger double tap without consuming the touch stream. */
final class MultiFingerDoubleTap {
    interface Listener {
        void onTwoFingerDoubleTap();
    }

    private static final long MAX_TAP_MS = 280;
    private static final long MAX_GAP_MS = 520;

    private final int slop;
    private final Listener listener;
    private final float[] startX = new float[10];
    private final float[] startY = new float[10];

    private boolean tracking;
    private boolean moved;
    private boolean invalid;
    private int maxPointers;
    private long downAt;
    private long lastTapAt;
    private boolean swallowing;
    private boolean cancelChildPending;

    MultiFingerDoubleTap(Context context, Listener listener) {
        this.listener = listener;
        slop = ViewConfiguration.get(context).getScaledTouchSlop() * 2;
    }

    /**
     * Feeds one event to the detector. Returns true when this is the final UP
     * of a two-finger tap; the caller should cancel the child touch so the
     * first tap of the double-tap shortcut cannot open a video.
     */
    boolean onTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking = true;
                moved = false;
                invalid = false;
                maxPointers = 1;
                downAt = event.getEventTime();
                swallowing = false;
                cancelChildPending = false;
                recordStarts(event);
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                maxPointers = Math.max(maxPointers, event.getPointerCount());
                if (event.getPointerCount() > 2) invalid = true;
                recordStarts(event);
                if (event.getPointerCount() >= 2) {
                    swallowing = true;
                    cancelChildPending = true;
                    return true;
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return false;
                int pointers = Math.min(event.getPointerCount(), 10);
                if (event.getPointerCount() > 2) invalid = true;
                for (int i = 0; i < pointers; i += 1) {
                    if (Math.abs(event.getX(i) - startX[i]) > slop
                        || Math.abs(event.getY(i) - startY[i]) > slop) {
                        moved = true;
                        break;
                    }
                }
                return swallowing;
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerCount() > 2) invalid = true;
                return swallowing;
            case MotionEvent.ACTION_UP:
                if (!tracking) return false;
                boolean consumed = swallowing;
                long now = event.getEventTime();
                boolean tap = !moved && !invalid && maxPointers == 2
                    && now - downAt <= MAX_TAP_MS;
                if (tap) {
                    if (lastTapAt > 0 && now - lastTapAt <= MAX_GAP_MS) {
                        lastTapAt = 0;
                        listener.onTwoFingerDoubleTap();
                    } else {
                        lastTapAt = now;
                    }
                } else {
                    lastTapAt = 0;
                }
                tracking = false;
                swallowing = false;
                cancelChildPending = false;
                return consumed;
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                swallowing = false;
                cancelChildPending = false;
                lastTapAt = 0;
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

    private void recordStarts(MotionEvent event) {
        int pointers = Math.min(event.getPointerCount(), 10);
        for (int i = 0; i < pointers; i += 1) {
            startX[i] = event.getX(i);
            startY[i] = event.getY(i);
        }
    }
}
