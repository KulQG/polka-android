package ru.polkann.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

final class AppTheme {
    private static final String PREFERENCES = "appearance";
    private static final String THEME = "theme";
    private static final int SYSTEM = 0;
    private static final int LIGHT = 1;
    private static final int DARK = 2;

    private AppTheme() {}

    static Context wrap(Context base) {
        int preference = mode(base);
        if (preference == SYSTEM) return base;
        Configuration override = new Configuration();
        int uiMode = base.getResources().getConfiguration().uiMode;
        override.uiMode = (uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | nightMode(preference, uiMode);
        return base.createConfigurationContext(override);
    }

    static void apply(Activity activity) {
        activity.setTheme(R.style.PolkaTheme);
    }

    static boolean recreateIfChanged(Activity activity) {
        int current = activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        int system = activity.getApplicationContext().getResources().getConfiguration().uiMode;
        if (current == nightMode(mode(activity), system)) return false;
        activity.recreate();
        return true;
    }

    static void showPicker(Activity activity) {
        int selected = mode(activity);
        new AlertDialog.Builder(activity)
            .setTitle("Оформление")
            .setSingleChoiceItems(new String[] { "Системная", "Светлая", "Тёмная" }, selected, (dialog, choice) -> {
                dialog.dismiss();
                if (choice == selected) return;
                preferences(activity).edit().putInt(THEME, choice).apply();
                activity.recreate();
            })
            .setNegativeButton("Отмена", null)
            .show();
    }

    private static int nightMode(int preference, int system) {
        if (preference == LIGHT) return Configuration.UI_MODE_NIGHT_NO;
        if (preference == DARK) return Configuration.UI_MODE_NIGHT_YES;
        return system & Configuration.UI_MODE_NIGHT_MASK;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    private static int mode(Context context) {
        return preferences(context).getInt(THEME, SYSTEM);
    }
}
