package ru.polkann.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.List;

final class ShelfRack extends View {
    private static final int BOOKS_PER_SHELF = 6;
    private static final float SECTION_WIDTH = 344;
    private static final float POST = 12;
    private static final float SECTION_STEP = SECTION_WIDTH - POST;
    private static final float ROW = 215;
    private static final float TOP = 12;
    private static final float BASE = 15;
    private static final float BOOK_WIDTH = 50;
    private static final float STEP = 51.5f;
    private static final float BOOK_LEFT = 18;
    private static final int CACHE_BYTES = 8 * 1024 * 1024;
    private static final int[] BITMAP_WIDTHS = {24, 32, 44, 60, 84, 116, 160, 224, 288};

    interface Listener {
        void open(ReadingBook book);
    }

    private record Layout(int sections, int rows) {
        float width() { return sections * SECTION_STEP + POST; }
        float height() { return TOP + rows * ROW + BASE; }

        float fit(float width, float height, float density) {
            return Math.min(Math.min(width / (width() + 12), height / (height() + 10)),
                    1.22f * density);
        }
    }

    private record Entry(ReadingBook book, float height, int color, int foil, Binding binding) {}
    private record Binding(String title, String author) {}
    private record RenderKey(Binding binding, int width, boolean title) {}

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final RectF scene = new RectF();
    private final RectF viewport = new RectF();
    private final RectF bitmapBounds = new RectF();
    private final ArrayList<Entry> entries = new ArrayList<>();
    private final LruCache<RenderKey, Bitmap> images = new LruCache<>(CACHE_BYTES) {
        @Override protected int sizeOf(RenderKey key, Bitmap image) {
            return image.getByteCount();
        }
    };
    private final Listener listener;
    private final RackCamera camera;
    private final boolean night;
    private final float density;
    private final Shader wood;
    private final Shader board;
    private final Shader back;
    private Layout layout = new Layout(1, 1);
    private ValueAnimator growth;
    private ValueAnimator selection;
    private float growthScale = 1;
    private float baselineScale = 1;
    private float drawScale = 1;
    private float renderScale = 1;
    private float originX;
    private float originY;
    private int selected = -1;
    private float lift;
    private int bitmapWidth;
    private boolean showTitle;
    private long renderDeadline;
    private int renderedBitmaps;
    private Runnable pendingOpen;

    ShelfRack(Context context, boolean night, Listener listener) {
        super(context);
        this.night = night;
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        camera = new RackCamera(this, new RackCamera.Listener() {
            @Override public void onBookTap(float x, float y) {
                int index = at(x, y);
                if (index >= 0) selectBook(index);
            }

            @Override public RectF getZoomTarget(float x, float y) {
                return zoomTarget(x, y);
            }
        });
        wood = new LinearGradient(0, 0, POST, 0, night
                ? new int[]{0xff4b2d26, 0xff956344, 0xff704a36, 0xff432921}
                : new int[]{0xffab744b, 0xffedc69c, 0xffd49d6e, 0xff92603b},
                new float[]{0, .24f, .74f, 1}, Shader.TileMode.CLAMP);
        board = new LinearGradient(0, 0, 0, 13, night
                ? new int[]{0xffad7851, 0xff835539, 0xff4a2d24}
                : new int[]{0xfff6dcb1, 0xffe6b987, 0xffaa744a},
                new float[]{0, .23f, 1}, Shader.TileMode.CLAMP);
        back = new LinearGradient(0, 0, 0, ROW, night
                ? new int[]{0xff332420, 0xff4d352a, 0xff35251f}
                : new int[]{0xffad7d56, 0xffdec5a4, 0xffcfab83},
                new float[]{0, .20f, 1}, Shader.TileMode.CLAMP);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setBooks(List<ReadingBook> books) {
        int previousCount = entries.size();
        Layout previousLayout = layout;
        camera.reset();
        resetSelection();
        entries.clear();
        for (ReadingBook book : books) {
            int color = SpineRenderer.clothColor(book.title, book.author);
            int foil = Color.red(color) > 200 && Color.green(color) > 190 ? 0xff785c31 : 0xffe9c879;
            entries.add(new Entry(book, SpineRenderer.heightFactor(book.title, book.author) * 193,
                    color, foil, new Binding(book.title, book.author)));
        }

        if (growth != null) growth.cancel();
        growthScale = 1;
        if (getWidth() > 0 && getHeight() > 0) {
            updateScene();
            if (previousCount > 0 && entries.size() > previousCount && isShown()
                    && !previousLayout.equals(layout)) {
                animateGrowth(previousLayout);
            }
        }
        invalidate();
    }

    private float availableWidth() {
        return Math.max(1, getWidth() - 24 * density);
    }

    private float availableHeight() {
        return Math.max(1, getHeight() - 14 * density);
    }

    private Layout chooseLayout(float width, float height) {
        int shelves = Math.max(1, (entries.size() + BOOKS_PER_SHELF - 1) / BOOKS_PER_SHELF);
        Layout best = new Layout(1, shelves);
        float bestScale = best.fit(width, height, density);
        for (int sections = 2; sections <= shelves; sections++) {
            Layout candidate = new Layout(sections, (shelves + sections - 1) / sections);
            float scale = candidate.fit(width, height, density);
            if (scale > bestScale || (scale == bestScale
                    && candidate.sections() * candidate.rows() < best.sections() * best.rows())) {
                best = candidate;
                bestScale = scale;
            }
            // Beyond the width limit, adding sections can only reduce the scale.
            if (width / (candidate.width() + 12) < bestScale) break;
        }
        return best;
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (growth != null) growth.cancel();
        growthScale = 1;
        resetSelection();
        camera.onSizeChanged(width, height);
        updateScene();
    }

    private void updateScene() {
        layout = chooseLayout(availableWidth(), availableHeight());
        baselineScale = layout.fit(availableWidth(), availableHeight(), density);
        positionRack();
        scene.set(originX - 3 * drawScale, originY - 6 * drawScale, originX + (layout.width() + 3) * drawScale,
                originY + (layout.height() + 6) * drawScale);
        camera.setScene(scene, 1.45f * density / baselineScale);
    }

    private void positionRack() {
        drawScale = baselineScale * growthScale;
        originX = (getWidth() - layout.width() * drawScale) / 2f;
        originY = (getHeight() - layout.height() * drawScale) / 2f;
    }

    private void animateGrowth(Layout previousLayout) {
        float start = Math.min(previousLayout.width() / layout.width(),
                previousLayout.height() / layout.height());
        growth = ValueAnimator.ofFloat(Math.max(.89f, start), 1f);
        growth.setDuration(300);
        growth.setInterpolator(new DecelerateInterpolator());
        growth.addUpdateListener(animation -> {
            growthScale = (float) animation.getAnimatedValue();
            positionRack();
            invalidate();
        });
        growth.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        renderScale = drawScale * camera.scale();
        camera.visibleBounds(viewport);
        viewport.set((viewport.left - originX) / drawScale, (viewport.top - originY) / drawScale,
                (viewport.right - originX) / drawScale, (viewport.bottom - originY) / drawScale);
        updateDetail();
        canvas.save();
        camera.apply(canvas);
        canvas.translate(originX, originY);
        canvas.scale(drawScale, drawScale);

        float width = layout.width();
        float height = layout.height();
        paint.setColor(night ? 0x32150000 : 0x22704021);
        canvas.drawRoundRect(-3, 5, width + 3, height + 6, 8, 8, paint);

        int firstSection = Math.max(0, (int) Math.floor((viewport.left - POST) / SECTION_STEP));
        int lastSection = Math.min(layout.sections() - 1, (int) Math.floor(viewport.right / SECTION_STEP));
        int firstRow = Math.max(0, (int) Math.floor((viewport.top - TOP - 13) / ROW));
        int lastRow = Math.min(layout.rows() - 1, (int) Math.floor((viewport.bottom - TOP + 15) / ROW));
        boolean grain = renderScale >= .36f * density;

        for (int row = firstRow; row <= lastRow; row++) {
            float y = TOP + row * ROW;
            for (int section = firstSection; section <= lastSection; section++) {
                int shelf = row * layout.sections() + section;
                float x = section * SECTION_STEP;
                drawCompartment(canvas, x, y, row, grain);
                int start = shelf * BOOKS_PER_SHELF;
                int end = Math.min(start + BOOKS_PER_SHELF, entries.size());
                for (int index = start; index < end; index++) {
                    if (index != selected) drawSpine(canvas, index, 0);
                }
                drawBoard(canvas, x, y + ROW - 13, shelf, grain);
                if (selected >= start && selected < end) drawSpine(canvas, selected, lift);
            }
        }
        for (int post = firstSection; post <= lastSection + 1; post++) {
            float x = post * SECTION_STEP;
            if (x + POST >= viewport.left && x <= viewport.right) drawPost(canvas, x, height);
        }
        if (viewport.top < 13) {
            paint.setShader(board);
            canvas.drawRoundRect(0, 0, width, 13, 2, 2, paint);
            paint.setShader(null);
            if (grain) {
                for (int section = firstSection; section <= lastSection; section++) {
                    canvas.save();
                    canvas.translate(section * SECTION_STEP, 0);
                    drawGrain(canvas, -1 - section);
                    canvas.restore();
                }
            }
        }
        canvas.restore();
    }

    private void updateDetail() {
        float width = renderScale * BOOK_WIDTH;
        float dpWidth = width / density;
        showTitle = dpWidth >= 30;
        bitmapWidth = 0;
        if (dpWidth >= 11) {
            int columns = (int) Math.ceil(viewport.width() / STEP) + 2;
            int rows = (int) Math.ceil(viewport.height() / ROW) + 2;
            int visibleLimit = Math.max(1, Math.min(entries.size(), columns * rows));
            // Reserve enough room for every visible binding at the chosen resolution.
            float maxWidth = (float) Math.sqrt(CACHE_BYTES * .85 / (16d * visibleLimit));
            float desiredWidth = showTitle ? width : Math.min(width, 60);
            for (int candidate : BITMAP_WIDTHS) {
                if (candidate > maxWidth) break;
                bitmapWidth = candidate;
                if (candidate >= desiredWidth) break;
            }
        }
        renderedBitmaps = 0;
        renderDeadline = System.nanoTime() + 5_000_000L;
    }

    private void drawCompartment(Canvas canvas, float x, float y, int row, boolean grain) {
        canvas.save();
        canvas.translate(x, y);
        paint.setShader(back);
        canvas.drawRect(1, -1, SECTION_WIDTH - 1, ROW, paint);
        paint.setShader(null);
        if (grain) {
            paint.setColor(night ? 0x31564430 : 0x1d7b4d2b);
            for (int i = 1; i < 7; i++) {
                float grainX = i * SECTION_WIDTH / 7f + ((row + i) % 4) * 4;
                canvas.drawLine(grainX, 0, grainX, ROW, paint);
            }
            paint.setColor(night ? 0x30000000 : 0x17723c1f);
            canvas.drawRect(11, 0, 17, ROW, paint);
            canvas.drawRect(SECTION_WIDTH - 17, 0, SECTION_WIDTH - 11, ROW, paint);
        }
        canvas.restore();
    }

    private void drawPost(Canvas canvas, float x, float height) {
        canvas.save();
        canvas.translate(x, 0);
        paint.setShader(wood);
        canvas.drawRoundRect(0, 3, POST, height, 2, 2, paint);
        paint.setShader(null);
        paint.setColor(night ? 0x09ffffff : 0x40fff0d4);
        canvas.drawLine(3, 10, 3, height - 4, paint);
        canvas.restore();
    }

    private void drawBoard(Canvas canvas, float x, float y, int shelf, boolean grain) {
        canvas.save();
        canvas.translate(x, y);
        paint.setColor(night ? 0xff835437 : 0xffebc395);
        path.reset();
        path.moveTo(16, -5);
        path.lineTo(SECTION_WIDTH - 16, -5);
        path.lineTo(SECTION_WIDTH - 8, 1);
        path.lineTo(8, 1);
        path.close();
        canvas.drawPath(path, paint);
        paint.setShader(board);
        canvas.drawRoundRect(7, 0, SECTION_WIDTH - 7, 13, 2, 2, paint);
        paint.setShader(null);
        if (grain) drawGrain(canvas, shelf);
        canvas.restore();
    }

    private void drawGrain(Canvas canvas, int shelf) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(.48f);
        for (int i = 0; i < 9; i++) {
            float x = 10 + Math.floorMod(i * 83 + shelf * 57, 178);
            float y = 2 + i * 1.12f;
            paint.setColor(i % 3 == 0 ? 0x29ffe5bf : 0x29764729);
            path.reset();
            path.moveTo(x, y);
            path.cubicTo(x + 40, y - 1, x + 96, y + 1, x + 136, y);
            canvas.drawPath(path, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    private void spineBounds(int index, float offset) {
        Entry entry = entries.get(index);
        int shelf = index / BOOKS_PER_SHELF;
        int section = shelf % layout.sections();
        int row = shelf / layout.sections();
        float x = section * SECTION_STEP + BOOK_LEFT + index % BOOKS_PER_SHELF * STEP;
        float y = TOP + (row + 1) * ROW - 15 - offset;
        rect.set(x, y - entry.height(), x + BOOK_WIDTH, y);
    }

    private void drawSpine(Canvas canvas, int index, float offset) {
        Entry entry = entries.get(index);
        spineBounds(index, offset);
        if (!RectF.intersects(viewport, rect)) return;
        if (offset > 0) {
            paint.setColor(0x41000000);
            canvas.drawRoundRect(rect.left + 2, rect.top + 4, rect.right + 3, rect.bottom + 5, 3, 3, paint);
        }
        Bitmap bitmap = bitmapWidth > 0 ? spineBitmap(entry) : null;
        if (bitmap == null) {
            drawDistantSpine(canvas, entry);
        } else {
            paint.setColor(Color.WHITE);
            canvas.drawBitmap(bitmap, null, rect, paint);
        }
    }

    private Bitmap spineBitmap(Entry entry) {
        RenderKey key = new RenderKey(entry.binding(), bitmapWidth, showTitle);
        Bitmap bitmap = images.get(key);
        if (bitmap != null) return bitmap;
        if (renderedBitmaps >= 12 || (renderedBitmaps >= 2 && System.nanoTime() > renderDeadline)) {
            postInvalidateOnAnimation();
            // The neighboring resolution can stand in while the view is moving.
            for (int candidate : BITMAP_WIDTHS) {
                if (candidate >= bitmapWidth) break;
                Bitmap cached = images.get(new RenderKey(entry.binding(), candidate, showTitle));
                if (cached != null) bitmap = cached;
            }
            return bitmap;
        }
        int height = Math.round(bitmapWidth * 3.85f);
        bitmap = Bitmap.createBitmap(bitmapWidth, height, Bitmap.Config.ARGB_8888);
        bitmapBounds.set(0, 0, bitmapWidth, height);
        SpineRenderer.draw(new Canvas(bitmap), bitmapBounds, key.binding().title(),
                key.binding().author(), key.title());
        images.put(key, bitmap);
        renderedBitmaps++;
        return bitmap;
    }

    private void drawDistantSpine(Canvas canvas, Entry entry) {
        paint.setColor(entry.color());
        canvas.drawRoundRect(rect, 2, 2, paint);
        paint.setColor(0x38000000);
        canvas.drawRect(rect.left, rect.top + 2, rect.left + 3, rect.bottom - 2, paint);
        paint.setColor(entry.foil());
        float foilThickness = Math.max(2, Math.min(7, .85f / renderScale));
        canvas.drawRect(rect.left + 4, rect.top + 8, rect.right - 4, rect.top + 8 + foilThickness, paint);
        canvas.drawRect(rect.left + 4, rect.bottom - 8 - foilThickness, rect.right - 4, rect.bottom - 8, paint);
    }

    private int at(float pixelX, float pixelY) {
        float x = (pixelX - originX) / drawScale;
        float y = (pixelY - originY) / drawScale;
        int section = (int) Math.floor(x / SECTION_STEP);
        int row = (int) Math.floor((y - TOP) / ROW);
        if (section < 0 || section >= layout.sections() || row < 0 || row >= layout.rows()) return -1;
        float localX = x - section * SECTION_STEP;
        int column = (int) Math.floor((localX - BOOK_LEFT) / STEP);
        if (column < 0 || column >= BOOKS_PER_SHELF) return -1;
        int index = (row * layout.sections() + section) * BOOKS_PER_SHELF + column;
        if (index >= entries.size()) return -1;
        spineBounds(index, 0);
        return (rect.contains(x, y) || (index == selected && rect.contains(x, y + lift))) ? index : -1;
    }

    private RectF zoomTarget(float pixelX, float pixelY) {
        float x = (pixelX - originX) / drawScale;
        float y = (pixelY - originY) / drawScale;
        if (x < 0 || x > layout.width() || y < 0 || y > layout.height()) return null;
        int section = Math.min(layout.sections() - 1, (int) (x / SECTION_STEP));
        int row = Math.max(0, Math.min(layout.rows() - 1, (int) ((y - TOP) / ROW)));
        float left = originX + section * SECTION_STEP * drawScale;
        float top = originY + (TOP + row * ROW) * drawScale;
        return new RectF(left, top, left + SECTION_WIDTH * drawScale, top + ROW * drawScale);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) resetSelection();
        return camera.onTouchEvent(event);
    }

    private void selectBook(int index) {
        resetSelection();
        selected = index;
        selection = ValueAnimator.ofFloat(0, 9);
        selection.setDuration(120);
        selection.setInterpolator(new DecelerateInterpolator());
        selection.addUpdateListener(animation -> {
            lift = (float) animation.getAnimatedValue();
            invalidate();
        });
        selection.start();
        performClick();
    }

    @Override public boolean performClick() {
        super.performClick();
        if (selected < 0) return false;
        int index = selected;
        pendingOpen = () -> {
            if (index != selected || !isShown()) return;
            ReadingBook book = entries.get(index).book();
            resetSelection();
            listener.open(book);
        };
        postDelayed(pendingOpen, 120);
        return true;
    }

    private void resetSelection() {
        if (pendingOpen != null) {
            removeCallbacks(pendingOpen);
            pendingOpen = null;
        }
        if (selection != null) selection.cancel();
        selected = -1;
        lift = 0;
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        resetSelection();
        camera.detach();
        if (growth != null) growth.cancel();
        growthScale = 1;
        positionRack();
        images.evictAll();
        super.onDetachedFromWindow();
    }
}
