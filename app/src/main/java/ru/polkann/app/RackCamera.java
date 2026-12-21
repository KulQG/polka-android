package ru.polkann.app;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

/** Camera coordinates are View pixels before camera.apply(), with overview zoom = 1. */
final class RackCamera {
    interface Listener {
        void onBookTap(float contentX, float contentY);
        RectF getZoomTarget(float contentX, float contentY);
    }

    private final View host;
    private final Listener listener;
    private final RectF scene = new RectF();
    private final GestureDetector taps;
    private final ScaleGestureDetector pinch;
    private final float slop;
    private int width, height;
    private float zoom = 1, panX, panY, maxZoom = 4;
    private float downX, downY, previousFocusX, previousFocusY;
    private boolean moved, multiTouch, cancelled;
    private ValueAnimator animation;

    RackCamera(View host, Listener listener) {
        this.host = host;
        this.listener = listener;
        slop = ViewConfiguration.get(host.getContext()).getScaledTouchSlop();
        taps = new GestureDetector(host.getContext(), new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (!cancelled && !multiTouch && !moved) {
                    listener.onBookTap(screenToContentX(e.getX()), screenToContentY(e.getY()));
                }
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (zoom > 1.01f) {
                    animateTo(1, 0, 0);
                } else {
                    RectF target = listener.getZoomTarget(screenToContentX(e.getX()), screenToContentY(e.getY()));
                    if (target != null && target.width() > 0 && target.height() > 0 && width > 0 && height > 0) {
                        float z = Math.min(maxZoom, Math.max(1.4f,
                                Math.min(width * .94f / target.width(), height * .90f / target.height())));
                        animateTo(z, width * .5f - target.centerX() * z,
                                height * .5f - target.centerY() * z);
                    }
                }
                moved = true;
                return true;
            }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (!multiTouch && !pinch.isInProgress() && zoom > 1.001f) {
                    panX -= dx;
                    panY -= dy;
                    clamp();
                    host.invalidate();
                }
                return true;
            }
        });
        taps.setIsLongpressEnabled(false);
        pinch = new ScaleGestureDetector(host.getContext(), new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector detector) {
                cancelAnimation();
                multiTouch = true;
                previousFocusX = detector.getFocusX();
                previousFocusY = detector.getFocusY();
                return true;
            }
            @Override public boolean onScale(ScaleGestureDetector detector) {
                float old = zoom;
                float next = Math.max(1, Math.min(maxZoom, old * detector.getScaleFactor()));
                float ratio = next / old;
                panX = detector.getFocusX() - (previousFocusX - panX) * ratio;
                panY = detector.getFocusY() - (previousFocusY - panY) * ratio;
                previousFocusX = detector.getFocusX();
                previousFocusY = detector.getFocusY();
                zoom = next;
                clamp();
                host.invalidate();
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
    }

    /** readableScale is the zoom multiplier at which a spine has readable physical size. */
    void setScene(RectF bounds, float readableScale) {
        scene.set(bounds);
        maxZoom = Math.max(4, Float.isFinite(readableScale) ? readableScale : 4);
        zoom = Math.max(1, Math.min(maxZoom, zoom));
        clamp();
    }

    void onSizeChanged(int w, int h) {
        if (width == w && height == h) return;
        width = w;
        height = h;
        reset();
    }

    boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancelAnimation();
            moved = multiTouch = cancelled = false;
            downX = event.getX();
            downY = event.getY();
            if (host.getParent() != null) host.getParent().requestDisallowInterceptTouchEvent(true);
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            multiTouch = moved = true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            float dx = event.getX() - downX, dy = event.getY() - downY;
            if (dx * dx + dy * dy > slop * slop) moved = true;
        } else if (action == MotionEvent.ACTION_CANCEL) {
            cancelled = true;
            cancelAnimation();
        }
        pinch.onTouchEvent(event);
        taps.onTouchEvent(event);
        if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && host.getParent() != null)
            host.getParent().requestDisallowInterceptTouchEvent(false);
        return true;
    }

    float scale() { return zoom; }
    float screenToContentX(float x) { return (x - panX) / zoom; }
    float screenToContentY(float y) { return (y - panY) / zoom; }
    void visibleBounds(RectF out) {
        out.set(screenToContentX(0), screenToContentY(0), screenToContentX(width), screenToContentY(height));
    }
    void apply(Canvas canvas) {
        canvas.translate(panX, panY);
        canvas.scale(zoom, zoom);
    }

    void reset() {
        cancelAnimation();
        cancelGestures();
        zoom = 1;
        panX = panY = 0;
        host.invalidate();
    }

    void detach() {
        cancelAnimation();
        cancelGestures();
    }

    private void cancelGestures() {
        cancelled = true;
        MotionEvent event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        taps.onTouchEvent(event);
        pinch.onTouchEvent(event);
        event.recycle();
        if (host.getParent() != null) host.getParent().requestDisallowInterceptTouchEvent(false);
    }

    private void clamp() {
        if (zoom <= 1.001f) {
            zoom = 1;
            panX = panY = 0;
            return;
        }
        panX = bound(panX, width, scene.left, scene.right);
        panY = bound(panY, height, scene.top, scene.bottom);
    }

    private float bound(float pan, float viewport, float start, float end) {
        if ((end - start) * zoom <= viewport) return viewport * .5f - (start + end) * .5f * zoom;
        return Math.max(viewport - end * zoom, Math.min(-start * zoom, pan));
    }

    private void cancelAnimation() {
        if (animation != null) {
            animation.cancel();
            animation = null;
        }
    }

    private void animateTo(float targetZoom, float targetX, float targetY) {
        cancelAnimation();
        float startZoom = zoom, startX = panX, startY = panY;
        animation = ValueAnimator.ofFloat(0, 1);
        animation.setDuration(280);
        animation.setInterpolator(new DecelerateInterpolator());
        animation.addUpdateListener(value -> {
            float fraction = (float) value.getAnimatedValue();
            zoom = startZoom + (targetZoom - startZoom) * fraction;
            panX = startX + (targetX - startX) * fraction;
            panY = startY + (targetY - startY) * fraction;
            clamp();
            host.invalidate();
        });
        animation.start();
    }
}
