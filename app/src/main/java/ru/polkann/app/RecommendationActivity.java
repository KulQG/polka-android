package ru.polkann.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class RecommendationActivity extends NavigationActivity {
    private static final String CONSENT = "deepseek_consent_v2";
    private static final int MATCH = -1;
    private static final int WRAP = -2;
    private static final Typeface SERIF = Typeface.create("serif", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Session session = new Session();

    private ScrollView scroll;
    private EditText wish;
    private Button submit;
    private Button more;
    private Button cancel;
    private Button key;
    private ProgressBar progress;
    private TextView status;
    private LinearLayout results;
    private List<RecommendationEngine.Pick> shown;
    private final Map<Button, RecommendationEngine.Pick> wishButtons = new LinkedHashMap<>();

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppTheme.wrap(base));
    }

    @Override protected void onCreate(Bundle state) {
        AppTheme.apply(this);
        super.onCreate(state);
        buildPage();
    }

    @Override protected void onResume() {
        super.onResume();
        if (AppTheme.recreateIfChanged(this)) return;
        boolean firstRender = shown == null;
        if (firstRender) wish.setText(session.wish);
        shown = null;
        session.onChanged = this::render;
        render();
        if (firstRender && session.scrollY > 0) {
            scroll.post(() -> scroll.scrollTo(0, session.scrollY));
        }
    }

    @Override protected void onPause() {
        session.wish = wish.getText().toString();
        session.scrollY = scroll.getScrollY();
        session.onChanged = null;
        super.onPause();
    }

    private void buildPage() {
        LinearLayout page = column();
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{getColor(R.color.paper), getColor(R.color.canvas)}));
        page.setFocusableInTouchMode(true);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1));
        LinearLayout body = column();
        body.setPadding(dp(18), dp(12), dp(18), dp(24));
        scroll.addView(body, new ScrollView.LayoutParams(MATCH, WRAP));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = heading("Для тебя", 32);
        header.addView(heading, new LinearLayout.LayoutParams(0, WRAP, 1));
        key = button("Ключ DeepSeek", false);
        key.setTextSize(13);
        key.setOnClickListener(v -> showKeyDialog(null));
        header.addView(key, new LinearLayout.LayoutParams(WRAP, WRAP));
        add(body, header, 0);

        View hero = RecommendationArt.readingRoom(this);
        add(body, hero, 12, dp(135));

        add(body, heading("Что почитаем дальше?", 30), 15);
        add(body, label("Три книги по твоей истории чтения и пожеланию.", 15, R.color.muted), 3);
        TextView wishLabel = label("Пожелание · необязательно", 14, R.color.ink);
        wishLabel.setTypeface(MEDIUM);
        add(body, wishLabel, 17);
        wish = new EditText(this);
        wish.setId(View.generateViewId());
        wish.setSaveEnabled(false);
        wishLabel.setLabelFor(wish.getId());
        wish.setTextSize(16);
        wish.setTextColor(getColor(R.color.ink));
        wish.setHintTextColor(getColor(R.color.hint));
        wish.setHint("Например, короткий детектив для отпуска");
        wish.setBackground(shape(R.color.input, 12, true));
        wish.setPadding(dp(13), dp(9), dp(13), dp(9));
        wish.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        wish.setFilters(new InputFilter[]{new InputFilter.LengthFilter(750)});
        wish.setMinLines(2);
        wish.setMaxLines(4);
        wish.setGravity(Gravity.TOP | Gravity.START);
        add(body, wish, 6);

        submit = button("Подобрать книги", true);
        submit.setOnClickListener(v -> requestRecommendation(false));
        add(body, submit, 11);

        LinearLayout feedback = new LinearLayout(this);
        feedback.setGravity(Gravity.CENTER_VERTICAL);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        progress.setIndeterminateTintList(ColorStateList.valueOf(getColor(R.color.action)));
        progress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams spinnerPosition = new LinearLayout.LayoutParams(dp(21), dp(21));
        spinnerPosition.setMarginEnd(dp(10));
        feedback.addView(progress, spinnerPosition);
        status = label("", 14, R.color.muted);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        feedback.addView(status, new LinearLayout.LayoutParams(0, WRAP, 1));
        cancel = button("Отменить", false);
        cancel.setOnClickListener(v -> session.cancel());
        LinearLayout.LayoutParams cancelPosition = new LinearLayout.LayoutParams(WRAP, WRAP);
        cancelPosition.setMarginStart(dp(6));
        feedback.addView(cancel, cancelPosition);

        results = column();
        add(body, results, 12);
        more = button("Ещё книги", true);
        more.setOnClickListener(v -> requestRecommendation(true));
        add(body, more, 11);
        add(body, feedback, 5);
        setPage(page, AppNavigation.Tab.RECOMMENDATIONS);
        page.requestFocus();
    }

    private void requestRecommendation(boolean append) {
        String requestedWish = append ? session.collectionWish : wish.getText().toString().trim();
        List<RecommendationEngine.Pick> previous = append ? session.picks : Collections.emptyList();
        List<ReadingBook> books = BookStore.list(this);
        if (!append && books.isEmpty() && requestedWish.isEmpty()) {
            wish.requestFocus();
            wish.setError("Пока полка пуста, укажи, что хочется почитать.");
            return;
        }
        wish.setError(null);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(wish.getWindowToken(), 0);
        wish.clearFocus();
        if (getPreferences(MODE_PRIVATE).getBoolean(CONSENT, false)) {
            startWithStoredKey(books, requestedWish, previous);
            return;
        }
        new AlertDialog.Builder(this).setTitle("Отправить данные в DeepSeek?")
                .setMessage("Для подбора приложение отправит в DeepSeek названия, авторов,"
                        + " оценки и до 700 символов каждого отзыва (до 60 книг с твоей полки),"
                        + " а также твоё пожелание. По кнопке «Ещё книги» приложение отправит"
                        + " исходное пожелание, названия и авторов всех книг из текущей подборки"
                        + " вместе с данными полки. DeepSeek тарифицирует запросы по API и может"
                        + " списать средства с твоего баланса."
                        + "\n\nСогласие запрашивается один раз. Подборка запускается только по твоей команде.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Продолжить", (dialog, choice) -> {
                    getPreferences(MODE_PRIVATE).edit().putBoolean(CONSENT, true).apply();
                    startWithStoredKey(books, requestedWish, previous);
                }).show();
    }

    private void startWithStoredKey(List<ReadingBook> books, String requestedWish,
                                    List<RecommendationEngine.Pick> previous) {
        String credential = DeepSeekKey.load(this);
        if (credential.isEmpty()) {
            showKeyDialog(entered -> session.start(entered, books, requestedWish, previous));
            return;
        }
        session.start(credential, books, requestedWish, previous);
    }

    private void showKeyDialog(java.util.function.Consumer<String> afterSave) {
        boolean replacing = DeepSeekKey.hasStored(this);
        LinearLayout form = column();
        form.setPadding(dp(24), dp(12), dp(24), 0);
        add(form, label(replacing
                ? "Введи новый API-ключ DeepSeek для замены сохранённого."
                : "Введи API-ключ DeepSeek для подбора книг.", 15, R.color.muted), 0);
        EditText secret = new EditText(this);
        secret.setSingleLine(true);
        secret.setTextSize(16);
        secret.setTextColor(getColor(R.color.ink));
        secret.setHint("API-ключ");
        secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        secret.setFilters(new InputFilter[]{new InputFilter.LengthFilter(256)});
        secret.setSaveEnabled(false);
        secret.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        add(form, secret, 7);

        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle("Ключ DeepSeek")
                .setView(form).setNegativeButton("Отмена", null)
                .setPositiveButton(afterSave == null ? "Сохранить" : "Сохранить и подобрать", null);
        if (replacing && afterSave == null) builder.setNeutralButton("Удалить", (dialog, choice) -> clearKey());
        AlertDialog dialog = builder.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(ignored -> secret.getText().clear());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String entered = secret.getText().toString().trim();
            if (entered.isEmpty()) {
                secret.setError("Введи API-ключ.");
                return;
            }
            try {
                DeepSeekKey.save(this, entered);
            } catch (IllegalArgumentException failure) {
                secret.setError("Проверь API-ключ.");
                return;
            } catch (IllegalStateException failure) {
                secret.setError("Не удалось сохранить ключ. Попробуй ещё раз.");
                return;
            }
            dialog.dismiss();
            if (afterSave != null) afterSave.accept(entered);
            else announce("Ключ сохранён.");
        });
    }

    private void clearKey() {
        try {
            DeepSeekKey.clear(this);
            getPreferences(MODE_PRIVATE).edit().remove(CONSENT).apply();
            announce("Ключ удалён.");
        } catch (IllegalStateException failure) {
            announce("Не удалось удалить ключ. Попробуй ещё раз.");
        }
    }

    private void announce(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void render() {
        boolean busy = session.work != null;
        key.setEnabled(!busy);
        submit.setEnabled(!busy);
        submit.setText(session.picks.isEmpty() ? "Подобрать книги" : "Начать новую подборку");
        more.setVisibility(session.picks.isEmpty() ? View.GONE : View.VISIBLE);
        more.setEnabled(!busy);
        more.setAlpha(busy ? .60f : 1f);
        submit.setAlpha(busy ? .60f : 1f);
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        cancel.setVisibility(busy ? View.VISIBLE : View.GONE);
        status.setTextColor(getColor(session.failed ? R.color.error : R.color.muted));
        status.setText(session.message);
        status.setVisibility(session.message.isEmpty() ? View.GONE : View.VISIBLE);
        if (busy || session.failed || session.cancelled) {
            scroll.post(() -> scroll.smoothScrollTo(0, status.getTop() + ((View) status.getParent()).getTop()));
        }
        if (shown == session.picks) return;
        List<RecommendationEngine.Pick> previous = shown;
        shown = session.picks;
        results.removeAllViews();
        wishButtons.clear();
        if (shown.isEmpty()) return;
        add(results, heading("Твоя подборка", 25), 0);
        if (!session.collectionWish.isEmpty()) {
            add(results, label(session.collectionWish, 15, R.color.muted), 3);
        }
        List<RecommendationEngine.Pick> visible = RecommendationEngine.unread(shown, BookStore.list(this));
        if (visible.isEmpty()) {
            add(results, label("Все книги из подборки уже на полке.", 15, R.color.muted), 8);
        }
        View firstNew = null;
        for (RecommendationEngine.Pick pick : visible) {
            View card = card(pick);
            add(results, card, 11);
            if (firstNew == null && previous != null && !previous.contains(pick)) firstNew = card;
        }
        refreshWishButtons();
        if (previous != null) {
            View first = firstNew;
            boolean appended = !previous.isEmpty() && shown.containsAll(previous);
            scroll.post(() -> scroll.smoothScrollTo(0,
                    results.getTop() + (appended && first != null ? first.getTop() : 0)));
        }
    }

    private View card(RecommendationEngine.Pick pick) {
        LinearLayout card = column();
        card.setBackground(shape(R.color.paper, 17, true));
        card.setPadding(dp(14), dp(14), dp(14), dp(10));

        LinearLayout identity = new LinearLayout(this);
        identity.setGravity(Gravity.CENTER_VERTICAL);
        View spine = RecommendationArt.binding(this, pick.title(), pick.author());
        LinearLayout.LayoutParams spinePosition = new LinearLayout.LayoutParams(dp(32), dp(112));
        spinePosition.setMarginEnd(dp(13));
        identity.addView(spine, spinePosition);
        LinearLayout details = column();
        identity.addView(details, new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView category = label(pick.category(), 13, R.color.action);
        category.setTypeface(MEDIUM);
        category.setBackground(shape(R.color.lavender, 8, false));
        category.setPadding(dp(8), dp(4), dp(8), dp(4));
        details.addView(category, new LinearLayout.LayoutParams(WRAP, WRAP));
        add(details, heading(pick.title(), 22), 6);
        add(details, label(pick.author(), 15, R.color.muted), 2);
        add(card, identity, 0);
        add(card, label(pick.reason(), 15, R.color.ink), 10);

        Button find = button("Найти в библиотеках", false);
        find.setOnClickListener(v -> MainActivity.openSearch(this, pick.title(), pick.author()));
        add(card, find, 12);
        Button wishAction = button("", false);
        wishButtons.put(wishAction, pick);
        add(card, wishAction, 6);
        return card;
    }

    private void refreshWishButtons() {
        wishButtons.forEach((button, pick) ->
                WishActions.bind(this, button, pick.title(), pick.author(), this::refreshWishButtons));
    }

    private TextView heading(String value, int size) {
        TextView text = label(value, size, R.color.ink);
        text.setTypeface(SERIF);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) text.setAccessibilityHeading(true);
        return text;
    }

    private TextView label(String value, int size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(getColor(color));
        return text;
    }

    private Button button(String text, boolean primary) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setTypeface(MEDIUM);
        button.setText(text);
        button.setTextSize(15);
        button.setTextColor(getColor(primary ? R.color.on_accent : R.color.action));
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(10), dp(7), dp(10), dp(7));
        button.setStateListAnimator(null);
        button.setElevation(0f);
        button.setTranslationZ(0f);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(getColor(R.color.line)),
                shape(primary ? R.color.accent : R.color.lavender, 12, false), null));
        return button;
    }

    private GradientDrawable shape(int color, int radius, boolean border) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(getColor(color));
        shape.setCornerRadius(dp(radius));
        if (border) shape.setStroke(dp(1), getColor(R.color.line));
        return shape;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private void add(LinearLayout parent, View child, int margin) {
        add(parent, child, margin, WRAP);
    }

    private void add(LinearLayout parent, View child, int margin, int height) {
        LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(MATCH, height);
        position.topMargin = dp(margin);
        parent.addView(child, position);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** In-memory state for the single recommendation tab, including background requests. */
    private static final class Session {
        private final Handler ui = new Handler(Looper.getMainLooper());
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private int generation;
        private Future<?> work;
        private List<RecommendationEngine.Pick> picks = Collections.emptyList();
        private String wish = "";
        private String collectionWish = "";
        private String message = "";
        private boolean failed;
        private boolean cancelled;
        private int scrollY;
        private Runnable onChanged;

        private void start(String credential, List<ReadingBook> books, String requestedWish,
                           List<RecommendationEngine.Pick> previous) {
            if (work != null) return;
            int request = ++generation;
            cancelled = false;
            failed = false;
            message = "Подбираем книги…";
            work = executor.submit(() -> {
                try {
                    List<RecommendationEngine.Pick> loaded = RecommendationEngine.recommend(
                            credential, books, requestedWish, previous);
                    ui.post(() -> complete(request, loaded, null, requestedWish, previous));
                } catch (RecommendationEngine.DeepSeekFailure failure) {
                    ui.post(() -> complete(request, null, failure.getMessage(), requestedWish, previous));
                } catch (IOException | RuntimeException failure) {
                    ui.post(() -> complete(request, null, "Не удалось подобрать книги. Попробуй ещё раз.",
                            requestedWish, previous));
                }
            });
            changed();
        }

        private void cancel() {
            if (work == null) return;
            generation++;
            work.cancel(true);
            work = null;
            failed = false;
            cancelled = true;
            message = "Подборка отменена.";
            changed();
        }

        private void complete(int request, List<RecommendationEngine.Pick> loaded, String error,
                              String requestedWish, List<RecommendationEngine.Pick> previous) {
            if (request != generation || work == null) return;
            work = null;
            failed = loaded == null || loaded.isEmpty();
            if (failed) {
                message = error == null ? "Не нашли новых книг. Попробуй ещё раз." : error;
            } else {
                picks = new ArrayList<>(previous);
                picks.addAll(loaded);
                collectionWish = requestedWish;
                message = loaded.size() == 3 ? "Подборка готова." : "Нашли меньше трёх новых книг.";
            }
            changed();
        }

        private void changed() {
            if (onChanged != null) onChanged.run();
        }

    }
}
