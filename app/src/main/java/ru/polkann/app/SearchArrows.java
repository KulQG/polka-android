package ru.polkann.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.view.View;

final class SearchArrows extends View {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);

    SearchArrows(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ink.setColor(context.getColor(R.color.arrows));
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setStrokeWidth(1.7f * getResources().getDisplayMetrics().density);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth(), height = getHeight();
        drawArrow(canvas, new PointF(width * .18f, height * .30f),
            new PointF(width * .19f, height * .63f), new PointF(width * .28f, height * .58f),
            new PointF(width * .36f, height * .94f), false);
        drawArrow(canvas, new PointF(width * .84f, height * .19f),
            new PointF(width * .82f, height * .59f), new PointF(width * .70f, height * .54f),
            new PointF(width * .62f, height * .92f), true);
    }

    private void drawArrow(Canvas canvas, PointF start, PointF bend, PointF curve, PointF end, boolean mirrored) {
        Path stroke = new Path();
        stroke.moveTo(start.x, start.y);
        stroke.cubicTo(bend.x, bend.y, curve.x, curve.y, end.x, end.y);
        float scale = getResources().getDisplayMetrics().density;
        float direction = mirrored ? -1 : 1;
        stroke.moveTo(end.x - 16 * direction * scale, end.y - 7 * scale);
        stroke.quadTo(end.x - 7 * direction * scale, end.y - 3 * scale, end.x, end.y);
        stroke.quadTo(end.x + 1 * direction * scale, end.y - 8 * scale,
            end.x + 1 * direction * scale, end.y - 16 * scale);
        canvas.drawPath(stroke, ink);
    }
}
