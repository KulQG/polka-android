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
    private static final int COLUMNS = 6;
    private static final float WIDTH = 344;
    private static final float ROW = 215;
    private static final float TOP = 12;
    private static final float BASE = 15;
    private static final float BOOK_WIDTH = 50;
    private static final float STEP = 51.5f;
    private static final float BOOK_LEFT = 18;
    private static final int CACHE_BYTES = 4 * 1024 * 1024;
    private static final int[] BITMAP_WIDTHS = {16, 22, 30, 40, 54, 72, 96, 128, 172, 224, 288};

    interface Listener {
        void open(ReadingBook book);
    }

    private record Entry(ReadingBook book, float height, int color) {}
    private record Binding(String title, String author) {}

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final ArrayList<Entry> entries = new ArrayList<>();
    private final LruCache<Binding, Bitmap> images = new LruCache<>(CACHE_BYTES) {
        @Override protected int sizeOf(Binding binding, Bitmap image) {
            return image.getByteCount();
        }
    };
    private final Listener listener;
    private final boolean night;
    private final float density;
    private final Shader wood;
    private final Shader board;
    private final Shader back;
    private ValueAnimator growth;
    private ValueAnimator selection;
    private float visibleRows = 1;
    private float scale = 1;
    private float originX;
    private float originY;
    private int selected = -1;
    private float lift;
    private int bitmapWidth;
    private Runnable pendingOpen;

    ShelfRack(Context context, boolean night, Listener listener) {
        super(context);
        this.night = night;
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        wood = new LinearGradient(0, 0, 12, 0, night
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
        int previousRows = rowCount();
        boolean wasEmpty = entries.isEmpty();
        resetSelection();
        entries.clear();
        for (ReadingBook book : books) {
            entries.add(new Entry(book, SpineRenderer.heightFactor(book.title, book.author) * 193,
                    SpineRenderer.clothColor(book.title, book.author)));
        }

        int rows = rowCount();
        if (growth != null) growth.cancel();
        if (!wasEmpty && previousRows < rows && isShown() && getWidth() > 0) {
            growth = ValueAnimator.ofFloat(visibleRows, rows);
            growth.setDuration(330);
            growth.setInterpolator(new DecelerateInterpolator());
            growth.addUpdateListener(animation -> {
                visibleRows = (float) animation.getAnimatedValue();
                invalidate();
            });
            growth.start();
        } else {
            visibleRows = rows;
        }
        invalidate();
    }

    private int rowCount() {
        return entries.isEmpty() ? 1 : 1 + (entries.size() - 1) / COLUMNS;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float rackHeight = TOP + ROW * visibleRows + BASE;
        float allowedWidth = Math.max(1, getWidth() - 24 * density);
        float allowedHeight = Math.max(1, getHeight() - 14 * density);
        scale = Math.min(Math.min(allowedWidth / (WIDTH + 12), allowedHeight / (rackHeight + 10)),
                1.22f * density);
        updateBitmapWidth(scale * BOOK_WIDTH);
        originX = (getWidth() - WIDTH * scale) / 2f;
        originY = 7 * density + Math.max(0, allowedHeight - rackHeight * scale) * .17f;
        canvas.save();
        canvas.translate(originX, originY);
        canvas.scale(scale, scale);

        paint.setColor(night ? 0x32150000 : 0x22704021);
        canvas.drawRoundRect(-3, 5, WIDTH + 3, rackHeight + 6, 8, 8, paint);
        canvas.save();
        canvas.clipRect(0, 0, WIDTH, rackHeight - BASE);
        int drawnRows = (int) Math.ceil(visibleRows);
        for (int row = 0; row < drawnRows; row++) {
            float y = TOP + row * ROW;
            drawCompartment(canvas, y, row);
            int start = row * COLUMNS;
            for (int index = start; index - start < COLUMNS && index < entries.size(); index++) {
                if (index != selected) drawSpine(canvas, index, 0);
            }
            drawBoard(canvas, y + ROW - 13, row, scale >= .36f);
            if (selected >= start && selected - start < COLUMNS) drawSpine(canvas, selected, lift);
        }
        canvas.restore();
        drawPost(canvas, 0, rackHeight);
        drawPost(canvas, WIDTH - 12, rackHeight);
        drawBoard(canvas, 0, -1, scale >= .36f);
        canvas.restore();
    }

    private void updateBitmapWidth(float drawnWidth) {
        int maxWidth = (int) Math.sqrt(CACHE_BYTES / (16d * Math.max(1, entries.size())));
        if (growth != null && growth.isRunning() && bitmapWidth > 0 && bitmapWidth <= maxWidth) return;
        int next = 0;
        if (drawnWidth >= 15) {
            for (int step : BITMAP_WIDTHS) {
                if (step > maxWidth) break;
                next = step;
                if (step >= drawnWidth) break;
            }
        }
        if (bitmapWidth != next) {
            bitmapWidth = next;
            images.evictAll();
        }
    }

    private void drawCompartment(Canvas canvas, float y, int row) {
        canvas.save();
        canvas.translate(0, y);
        paint.setShader(back);
        canvas.drawRect(1, -1, WIDTH - 1, ROW, paint);
        paint.setShader(null);
        if (scale >= .36f) {
            paint.setColor(night ? 0x31564430 : 0x1d7b4d2b);
            for (int i = 1; i < 7; i++) {
                float x = i * WIDTH / 7f + ((row + i) % 4) * 4;
                canvas.drawLine(x, 0, x, ROW, paint);
            }
            paint.setColor(night ? 0x30000000 : 0x17723c1f);
            canvas.drawRect(11, 0, 17, ROW, paint);
            canvas.drawRect(WIDTH - 17, 0, WIDTH - 11, ROW, paint);
        }
        canvas.restore();
    }

    private void drawPost(Canvas canvas, float x, float height) {
        canvas.save();
        canvas.translate(x, 0);
        paint.setShader(wood);
        canvas.drawRoundRect(0, 3, 12, height, 2, 2, paint);
        paint.setShader(null);
        paint.setColor(night ? 0x09ffffff : 0x40fff0d4);
        canvas.drawLine(3, 10, 3, height - 4, paint);
        canvas.restore();
    }

    private void drawBoard(Canvas canvas, float y, int row, boolean grain) {
        canvas.save();
        canvas.translate(0, y);
        paint.setColor(night ? 0xff835437 : 0xffebc395);
        if (row >= 0) {
            path.reset();
            path.moveTo(16, -5);
            path.lineTo(WIDTH - 16, -5);
            path.lineTo(WIDTH - 8, 1);
            path.lineTo(8, 1);
            path.close();
            canvas.drawPath(path, paint);
        }
        float left = row < 0 ? 0 : 7;
        paint.setShader(board);
        canvas.drawRoundRect(left, 0, WIDTH - left, 13, 2, 2, paint);
        paint.setShader(null);
        if (grain) {
            for (int i = 0; i < 9; i++) {
                float x = 10 + Math.floorMod(i * 83 + row * 57, 178);
                float grainY = 2 + i * 1.12f;
                paint.setColor(i % 3 == 0 ? 0x29ffe5bf : 0x29764729);
                path.reset();
                path.moveTo(x, grainY);
                path.cubicTo(x + 40, grainY - 1, x + 96, grainY + 1, x + 136, grainY);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(.48f);
                canvas.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
        canvas.restore();
    }

    private void spineBounds(int index, float offset) {
        Entry entry = entries.get(index);
        float x = BOOK_LEFT + index % COLUMNS * STEP;
        float y = TOP + (index / COLUMNS + 1) * ROW - 15 - offset;
        rect.set(x, y - entry.height(), x + BOOK_WIDTH, y);
    }

    private void drawSpine(Canvas canvas, int index, float offset) {
        Entry entry = entries.get(index);
        spineBounds(index, offset);
        if (bitmapWidth == 0 || scale * BOOK_WIDTH < 15) {
            paint.setColor(entry.color());
            canvas.drawRect(rect, paint);
            return;
        }
        if (offset > 0) {
            paint.setColor(0x41000000);
            canvas.drawRoundRect(rect.left + 2, rect.top + 4, rect.right + 3, rect.bottom + 5, 3, 3, paint);
        }
        Binding binding = new Binding(entry.book().title, entry.book().author);
        Bitmap bitmap = images.get(binding);
        if (bitmap == null) {
            int height = Math.round(bitmapWidth * 3.85f);
            bitmap = Bitmap.createBitmap(bitmapWidth, height, Bitmap.Config.ARGB_8888);
            SpineRenderer.draw(new Canvas(bitmap), new RectF(0, 0, bitmapWidth, height),
                    binding.title(), binding.author());
            images.put(binding, bitmap);
        }
        paint.setColor(Color.WHITE);
        canvas.drawBitmap(bitmap, null, rect, paint);
    }

    private int at(float pixelX, float pixelY) {
        float x = (pixelX - originX) / scale;
        float y = (pixelY - originY) / scale;
        int column = (int) Math.floor((x - BOOK_LEFT) / STEP);
        int row = (int) Math.floor((y - TOP) / ROW);
        if (column < 0 || column >= COLUMNS || row < 0 || row >= visibleRows
                || y > TOP + ROW * visibleRows) return -1;
        int index = row * COLUMNS + column;
        if (index >= entries.size()) return -1;
        spineBounds(index, 0);
        return (rect.contains(x, y) || (index == selected && rect.contains(x, y + lift))) ? index : -1;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                resetSelection();
                selected = at(event.getX(), event.getY());
                if (selected < 0) return false;
                animateLift(9, 135);
                return true;
            case MotionEvent.ACTION_MOVE:
                return true;
            case MotionEvent.ACTION_UP:
                if (selected >= 0 && selected == at(event.getX(), event.getY())) {
                    performClick();
                } else {
                    resetSelection();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                resetSelection();
                return true;
            default:
                return true;
        }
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
        postDelayed(pendingOpen, 140);
        return true;
    }

    private void animateLift(float end, long duration) {
        selection = ValueAnimator.ofFloat(lift, end);
        selection.setDuration(duration);
        selection.setInterpolator(new DecelerateInterpolator());
        selection.addUpdateListener(animation -> {
            lift = (float) animation.getAnimatedValue();
            invalidate();
        });
        selection.start();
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
        if (growth != null) growth.cancel();
        visibleRows = rowCount();
        images.evictAll();
        super.onDetachedFromWindow();
    }
}
