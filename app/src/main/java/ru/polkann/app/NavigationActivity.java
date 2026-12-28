package ru.polkann.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.view.View;
import android.widget.LinearLayout;

abstract class NavigationActivity extends Activity {
    private static AppNavigation.Tab previousTab;
    private AppNavigation navigation;
    private View page;

    final void setPage(View content, AppNavigation.Tab tab) {
        page = content;
        navigation = new AppNavigation(this, tab);
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(getColor(R.color.canvas));
        screen.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));
        screen.addView(navigation, new LinearLayout.LayoutParams(-1, -2));
        setContentView(screen);
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        AppNavigation.Tab selected = navigation.selected;
        if (previousTab != null && previousTab != selected) {
            int direction = Integer.signum(selected.ordinal() - previousTab.ordinal());
            page.animate().cancel();
            page.setTranslationX(direction * 16 * getResources().getDisplayMetrics().density);
            page.setAlpha(0f);
            page.animate().translationX(0).alpha(1).setDuration(180).start();
            navigation.moveIndicator(previousTab);
        }
        previousTab = selected;
    }

    static void open(Activity activity, Intent intent) {
        activity.startActivity(intent);
        activity.overridePendingTransition(0, 0);
    }

    @Override public void finish() {
        super.finish();
        if (!isTaskRoot()) overridePendingTransition(0, 0);
    }
}
