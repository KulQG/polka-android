package ru.polkann.app;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

final class AppNavigation {
    private AppNavigation() {}

    static View create(Activity activity, boolean isShelf) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(activity.getColor(R.color.canvas));
        View line = new View(activity);
        line.setBackgroundColor(activity.getColor(R.color.line));
        bar.addView(line, new LinearLayout.LayoutParams(-1, dp(activity, 1)));

        LinearLayout tabs = new LinearLayout(activity);
        tabs.setPadding(dp(activity, 12), dp(activity, 5), dp(activity, 12), dp(activity, 5));
        bar.addView(tabs, new LinearLayout.LayoutParams(-1, -2));
        Button shelf = tab(activity, "Моя полка", isShelf);
        Button search = tab(activity, "Поиск", !isShelf);
        shelf.setOnClickListener(v -> {
            if (!isShelf) activity.finish();
        });
        search.setOnClickListener(v -> {
            if (isShelf) MainActivity.openSearch(activity, null, null);
        });
        tabs.addView(shelf, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams searchPosition = new LinearLayout.LayoutParams(0, -2, 1);
        searchPosition.setMarginStart(dp(activity, 8));
        tabs.addView(search, searchPosition);
        return bar;
    }

    private static Button tab(Activity activity, String label, boolean selected) {
        Button button = new Button(activity);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(14);
        button.setSelected(selected);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(activity.getColor(selected ? R.color.action : R.color.muted));
        button.setMinHeight(dp(activity, 48));
        button.setMinimumHeight(dp(activity, 48));
        button.setPadding(dp(activity, 8), dp(activity, 8), dp(activity, 8), dp(activity, 8));
        button.setStateListAnimator(null);
        button.setElevation(0f);
        button.setTranslationZ(0f);
        GradientDrawable background = new GradientDrawable();
        background.setColor(selected ? activity.getColor(R.color.lavender) : Color.TRANSPARENT);
        background.setCornerRadius(dp(activity, 13));
        button.setBackground(new RippleDrawable(
            ColorStateList.valueOf(activity.getColor(R.color.line)), background, null));
        return button;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
