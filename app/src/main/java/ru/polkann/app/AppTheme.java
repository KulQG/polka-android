package ru.polkann.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

final class AppTheme {
    private static final String PREFERENCES = "appearance";
    private static final String THEME = "theme";
    private static final String PALETTE = "palette";
    private static final int SYSTEM = 0;
    private static final int LIGHT = 1;
    private static final int DARK = 2;

    private record Palette(String name, int swatch, int style) {}

    private static final Palette[] PALETTES = {
        new Palette("Сирень", R.color.violet, R.style.PaletteViolet),
        new Palette("Океан", R.color.ocean, R.style.PaletteOcean),
        new Palette("Хвоя", R.color.pine, R.style.PalettePine),
        new Palette("Терракота", R.color.clay, R.style.PaletteClay)
    };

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
        activity.getTheme().applyStyle(PALETTES[palette(activity)].style(), true);
    }

    static android.graphics.drawable.Drawable controlBackground(Context context,
            android.graphics.drawable.Drawable surface) {
        GradientDrawable outline = new GradientDrawable();
        outline.setColor(android.graphics.Color.TRANSPARENT);
        outline.setCornerRadius(12 * context.getResources().getDisplayMetrics().density);
        outline.setStroke(Math.round(2 * context.getResources().getDisplayMetrics().density),
                context.getColor(R.color.accent));
        android.graphics.drawable.Drawable focusedSurface = surface.getConstantState() == null
                ? surface : surface.getConstantState().newDrawable(context.getResources()).mutate();
        android.graphics.drawable.LayerDrawable focused = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[] { focusedSurface, outline });
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] { android.R.attr.state_focused }, focused);
        states.addState(new int[0], surface);
        return states;
    }

    static void styleField(EditText input) {
        Context context = input.getContext();
        float density = input.getResources().getDisplayMetrics().density;
        GradientDrawable surface = new GradientDrawable();
        surface.setCornerRadius(12 * density);
        surface.setColor(context.getColor(R.color.input));
        surface.setStroke(Math.round(density), context.getColor(R.color.line));
        GradientDrawable focused = new GradientDrawable();
        focused.setCornerRadius(12 * density);
        focused.setColor(context.getColor(R.color.input));
        focused.setStroke(Math.round(2 * density), context.getColor(R.color.accent));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] { android.R.attr.state_focused }, focused);
        states.addState(new int[0], surface);
        input.setBackground(states);
        input.setTextColor(context.getColor(R.color.ink));
        input.setHintTextColor(context.getColor(R.color.hint));
        int horizontal = Math.round(12 * density);
        int vertical = Math.round(10 * density);
        input.setPadding(horizontal, vertical, horizontal, vertical);
        input.setMinHeight(Math.round(48 * density));
    }

    static boolean recreateIfChanged(Activity activity) {
        int current = activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        int system = activity.getApplicationContext().getResources().getConfiguration().uiMode;
        if (current == nightMode(mode(activity), system)
                && activity.getColor(R.color.accent) == activity.getColor(PALETTES[palette(activity)].swatch())) {
            return false;
        }
        activity.recreate();
        return true;
    }

    static void showPicker(Activity activity) {
        int selectedMode = mode(activity);
        int selectedPalette = palette(activity);
        int padding = Math.round(activity.getResources().getDisplayMetrics().density * 24);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(padding, 0, padding, 0);
        RadioGroup modes = choices(form, "Тема");
        option(modes, "Системная");
        option(modes, "Светлая");
        option(modes, "Тёмная");
        modes.check(modes.getChildAt(selectedMode).getId());

        RadioGroup palettes = choices(form, "Цвет акцента");
        for (Palette palette : PALETTES) {
            RadioButton radio = option(palettes, palette.name());
            GradientDrawable swatch = new GradientDrawable();
            swatch.setShape(GradientDrawable.OVAL);
            swatch.setColor(activity.getColor(palette.swatch()));
            swatch.setBounds(0, 0, padding, padding);
            radio.setCompoundDrawablePadding(Math.round(10 * activity.getResources().getDisplayMetrics().density));
            radio.setCompoundDrawablesRelative(null, null, swatch, null);
        }
        palettes.check(palettes.getChildAt(selectedPalette).getId());
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        new AlertDialog.Builder(activity)
            .setTitle("Оформление")
            .setView(scroll)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Применить", (dialog, ignored) -> {
                int nextMode = checkedIndex(modes);
                int nextPalette = checkedIndex(palettes);
                if (nextMode == selectedMode && nextPalette == selectedPalette) return;
                preferences(activity).edit().putInt(THEME, nextMode).putInt(PALETTE, nextPalette).apply();
                activity.recreate();
            })
            .show();
    }

    private static RadioGroup choices(LinearLayout form, String title) {
        TextView heading = new TextView(form.getContext());
        heading.setText(title);
        heading.setTextSize(15);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setTextColor(form.getContext().getColor(R.color.action));
        int space = Math.round(form.getResources().getDisplayMetrics().density * 8);
        heading.setPadding(0, space, 0, 0);
        form.addView(heading);
        RadioGroup group = new RadioGroup(form.getContext());
        form.addView(group);
        return group;
    }

    private static RadioButton option(RadioGroup group, String title) {
        RadioButton radio = new RadioButton(group.getContext());
        radio.setText(title);
        radio.setButtonTintList(group.getContext().getColorStateList(R.color.control_tint));
        radio.setTextSize(16);
        radio.setMinHeight(Math.round(group.getResources().getDisplayMetrics().density * 48));
        group.addView(radio, new RadioGroup.LayoutParams(
                RadioGroup.LayoutParams.MATCH_PARENT, RadioGroup.LayoutParams.WRAP_CONTENT));
        return radio;
    }

    private static int checkedIndex(RadioGroup group) {
        return group.indexOfChild(group.findViewById(group.getCheckedRadioButtonId()));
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
        int mode = preferences(context).getInt(THEME, SYSTEM);
        return mode >= SYSTEM && mode <= DARK ? mode : SYSTEM;
    }

    private static int palette(Context context) {
        int index = preferences(context).getInt(PALETTE, 0);
        return index >= 0 && index < PALETTES.length ? index : 0;
    }
}
