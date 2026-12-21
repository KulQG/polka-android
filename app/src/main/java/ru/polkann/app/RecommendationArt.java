package ru.polkann.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

final class RecommendationArt {
    private RecommendationArt() {}

    static View readingRoom(Context context) {
        return new ReadingRoom(context);
    }

    static View binding(Context context, String title, String author) {
        View view = new View(context) {
            private final RectF bounds = new RectF();

            @Override protected void onDraw(Canvas canvas) {
                bounds.set(0, 0, getWidth(), getHeight());
                SpineRenderer.draw(canvas, bounds, title, author, false);
            }
        };
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    private static final class ReadingRoom extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds = new RectF();
        private final Path path = new Path();
        private final int line;
        private final int paper;
        private final int lavender;
        private final int accent;

        ReadingRoom(Context context) {
            super(context);
            line = context.getColor(R.color.line);
            paper = context.getColor(R.color.paper);
            lavender = context.getColor(R.color.lavender);
            accent = context.getColor(R.color.action);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = Math.min(getWidth() / 360f, getHeight() / 144f);
            paint.setColor(lavender);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), 16 * scale, 16 * scale, paint);

            canvas.save();
            canvas.translate((getWidth() - 360 * scale) / 2, (getHeight() - 144 * scale) / 2);
            canvas.scale(scale, scale);

            path.reset();
            path.moveTo(143, 111);
            path.lineTo(143, 57);
            path.cubicTo(143, 11, 217, 11, 217, 57);
            path.lineTo(217, 111);
            path.close();
            paint.setColor(paper);
            canvas.drawPath(path, paint);
            paint.setColor(line);
            paint.setStrokeWidth(1);
            canvas.drawLine(180, 23, 180, 110, paint);
            canvas.drawLine(144, 60, 216, 60, paint);
            glint(canvas, 75, 38, 6);
            glint(canvas, 246, 40, 8);
            glint(canvas, 283, 62, 4);
            glint(canvas, 180, 42, 8);

            paint.setColor(line);
            canvas.drawRoundRect(48, 116, 312, 124, 3, 3, paint);
            paint.setColor(accent);
            paint.setAlpha(120);
            canvas.drawRoundRect(48, 115, 312, 118, 1, 1, paint);
            paint.setAlpha(255);

            spine(canvas, 78, 51, 96, "Маленький принц");
            spine(canvas, 98, 59, 114, "Мастер и Маргарита");
            spine(canvas, 116, 43, 136, "Моби Дик");
            canvas.save();
            canvas.rotate(-13, 144, 115);
            spine(canvas, 138, 64, 154, "Хоббит");
            canvas.restore();

            paint.setColor(0xff6a382e);
            canvas.drawRoundRect(193, 103, 273, 115, 3, 3, paint);
            paint.setColor(0xffebdabb);
            canvas.drawRoundRect(203, 106, 273, 113, 1, 1, paint);
            paint.setColor(0xff283c5a);
            canvas.drawRoundRect(187, 92, 263, 103, 3, 3, paint);
            paint.setColor(0xffebdabb);
            canvas.drawRoundRect(189, 94, 254, 101, 1, 1, paint);
            paint.setColor(0xff6d455d);
            canvas.drawRoundRect(201, 82, 266, 92, 3, 3, paint);
            paint.setColor(0xffebdabb);
            canvas.drawRoundRect(210, 84, 265, 90, 1, 1, paint);
            canvas.restore();
        }

        private void spine(Canvas canvas, int left, int top, int right, String title) {
            bounds.set(left, top, right, 115);
            SpineRenderer.draw(canvas, bounds, title, "", false);
        }

        private void glint(Canvas canvas, float x, float y, float radius) {
            paint.setColor(accent);
            paint.setAlpha(155);
            path.reset();
            path.moveTo(x, y - radius);
            path.lineTo(x + radius / 4, y - radius / 4);
            path.lineTo(x + radius, y);
            path.lineTo(x + radius / 4, y + radius / 4);
            path.lineTo(x, y + radius);
            path.lineTo(x - radius / 4, y + radius / 4);
            path.lineTo(x - radius, y);
            path.lineTo(x - radius / 4, y - radius / 4);
            path.close();
            canvas.drawPath(path, paint);
            paint.setAlpha(255);
        }
    }
}
