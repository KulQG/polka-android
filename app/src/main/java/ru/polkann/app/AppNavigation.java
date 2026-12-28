package ru.polkann.app;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.widget.ImageButton;
import android.widget.LinearLayout;

final class AppNavigation extends LinearLayout {
    enum Tab {
        SHELF("Моя полка", R.drawable.ic_shelf),
        SEARCH("Поиск", R.drawable.ic_search),
        RECOMMENDATIONS("Для тебя", R.drawable.ic_recommendations);

        final String label;
        final int icon;

        Tab(String label, int icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    final Tab selected;
    private final Paint indicator = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private float position;
    private ValueAnimator animator;

    AppNavigation(NavigationActivity activity, Tab selected) {
        super(activity);
        this.selected = selected;
        position = selected.ordinal();
        density = getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackgroundColor(activity.getColor(R.color.canvas));
        indicator.setColor(activity.getColor(R.color.accent));
        for (Tab tab : Tab.values()) {
            ImageButton button = new ImageButton(activity);
            button.setImageResource(tab.icon);
            button.setContentDescription(tab.label);
            button.setTooltipText(tab.label);
            button.setSelected(tab == selected);
            button.setColorFilter(activity.getColor(tab == selected ? R.color.accent : R.color.muted));
            button.setBackgroundResource(android.R.drawable.list_selector_background);
            button.setOnClickListener(v -> {
                if (tab == selected) return;
                switch (tab) {
                    case SHELF -> NavigationActivity.open(activity, new Intent(activity, ShelfActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                    case SEARCH -> MainActivity.openSearch(activity, null, null);
                    case RECOMMENDATIONS -> NavigationActivity.open(activity,
                            new Intent(activity, RecommendationActivity.class)
                                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                }
            });
            addView(button, new LayoutParams(0, Math.round(56 * density), 1f));
        }
    }

    void moveIndicator(Tab from) {
        if (animator != null) animator.cancel();
        position = from.ordinal();
        animator = ValueAnimator.ofFloat(position, selected.ordinal());
        animator.setDuration(220);
        animator.addUpdateListener(animation -> {
            position = (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float center = (position + 0.5f) * getWidth() / getChildCount();
        float radius = 1.5f * density;
        canvas.drawRoundRect(center - 14 * density, 0, center + 14 * density, 2 * radius,
                radius, radius, indicator);
    }
}
