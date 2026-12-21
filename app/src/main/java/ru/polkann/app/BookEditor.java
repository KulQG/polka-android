package ru.polkann.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.res.ColorStateList;
import android.database.sqlite.SQLiteException;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RatingBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.WeakHashMap;

/** The add/edit dialog shared by search and the personal bookshelf. */
public final class BookEditor {
    private static final String STATE_KEY = "ru.polkann.app.book_editor";
    private static final Locale RUSSIAN = Locale.forLanguageTag("ru");
    private static final DateTimeFormatter DISPLAY_DATE =
            DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(RUSSIAN);
    private static final WeakHashMap<Activity, WeakReference<BookEditor>> OPEN = new WeakHashMap<>();

    private final Activity activity;
    private final long id;
    private final long wishId;
    private final Runnable onSaved;
    private final EditText title;
    private final EditText author;
    private final EditText review;
    private final RatingBar rating;
    private final TextView ratingValue;
    private final TextView saveError;
    private final Button clearRating;
    private final Button date;
    private final Button clearDate;
    private final ScrollView scroll;
    private final AlertDialog dialog;
    private DatePickerDialog datePicker;
    private String readDate;

    public static void open(Activity activity, ReadingBook existing, String title, String author,
                            Runnable onSaved) {
        open(activity, existing, 0, title, author, onSaved);
    }

    static void openWish(Activity activity, ReadingBook wish, Runnable changed) {
        open(activity, null, wish.id, wish.title, wish.author, changed);
    }

    private static void open(Activity activity, ReadingBook existing, long wishId, String title,
                             String author, Runnable onSaved) {
        BookEditor current = activeEditor(activity);
        if (current != null) return;
        Bundle draft = new Bundle();
        draft.putLong("id", existing == null ? 0 : existing.id);
        draft.putLong("wishId", wishId);
        draft.putString("title", existing == null ? BookStore.trim(title) : existing.title);
        draft.putString("author", existing == null ? BookStore.trim(author) : existing.author);
        draft.putString("review", existing == null ? "" : existing.review);
        draft.putInt("rating", existing == null ? 0 : existing.ratingHalf);
        draft.putString("readDate", existing == null ? "" : existing.readDate);
        new BookEditor(activity, draft, onSaved);
    }

    public static void saveState(Activity activity, Bundle outState) {
        BookEditor editor = activeEditor(activity);
        if (editor != null) outState.putBundle(STATE_KEY, editor.draft());
    }

    public static void restore(Activity activity, Bundle state, Runnable onSaved) {
        if (state == null || activeEditor(activity) != null) return;
        Bundle draft = state.getBundle(STATE_KEY);
        if (draft != null) new BookEditor(activity, draft, onSaved);
    }

    public static void close(Activity activity) {
        BookEditor editor = activeEditor(activity);
        if (editor != null) editor.dialog.dismiss();
    }

    private static BookEditor activeEditor(Activity activity) {
        WeakReference<BookEditor> reference = OPEN.get(activity);
        return reference == null ? null : reference.get();
    }

    private BookEditor(Activity activity, Bundle draft, Runnable onSaved) {
        this.activity = activity;
        this.id = draft.getLong("id");
        this.wishId = draft.getLong("wishId");
        this.onSaved = onSaved;
        this.readDate = draft.getString("readDate", "");
        scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(color(R.color.paper));
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setFocusableInTouchMode(true);
        form.setPadding(dp(20), dp(12), dp(20), dp(16));
        scroll.addView(form, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        title = field(form, "Название", "Введите название книги", draft.getString("title", ""), false);
        author = field(form, "Автор", "Укажите автора, если известен", draft.getString("author", ""), false);
        title.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_NEXT);
        title.setNextFocusForwardId(author.getId());
        author.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_NEXT);

        addLabel(form, "Оценка");
        rating = new RatingBar(activity);
        rating.setNumStars(5);
        rating.setStepSize(0.5f);
        rating.setRating(draft.getInt("rating") / 2f);
        rating.setContentDescription("Оценка книги");
        rating.setProgressTintList(ColorStateList.valueOf(color(R.color.accent)));
        rating.setSecondaryProgressTintList(ColorStateList.valueOf(color(R.color.line)));
        rating.setProgressBackgroundTintList(ColorStateList.valueOf(color(R.color.line)));
        form.addView(rating, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ratingValue = caption("");
        form.addView(ratingValue);
        clearRating = action("Сбросить оценку");
        form.addView(clearRating);
        clearRating.setOnClickListener(v -> rating.setRating(0f));
        rating.setOnRatingBarChangeListener((bar, value, fromUser) -> refreshRating());
        refreshRating();

        addLabel(form, "Дата прочтения");
        date = action("");
        form.addView(date);
        clearDate = action("Очистить дату");
        form.addView(clearDate);
        date.setOnClickListener(v -> showDatePicker(readDate.isEmpty() ? LocalDate.now() : LocalDate.parse(readDate)));
        clearDate.setOnClickListener(v -> {
            readDate = "";
            refreshDate();
        });
        refreshDate();
        review = field(form, "Личный отзыв", "Добавьте свои впечатления", draft.getString("review", ""), true);
        author.setNextFocusForwardId(review.getId());

        saveError = caption("");
        saveError.setTextColor(color(R.color.error));
        saveError.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        saveError.setVisibility(View.GONE);
        form.addView(saveError);

        dialog = new AlertDialog.Builder(activity)
                .setTitle(wishId != 0 ? "Отметить прочитанной"
                        : id == 0 ? "Добавить книгу" : "Редактировать запись")
                .setView(scroll)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить", null)
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnDismissListener(ignored -> {
            if (datePicker != null) datePicker.dismiss();
            if (activeEditor(activity) == this) OPEN.remove(activity);
        });
        OPEN.put(activity, new WeakReference<>(this));
        Window window = dialog.getWindow();
        if (window != null) window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                        | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        form.requestFocus();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> save());
        scroll.post(() -> restorePosition(draft));
    }

    private EditText field(LinearLayout form, String labelText, String hint, String initial, boolean multiline) {
        TextView label = addLabel(form, labelText);
        EditText input = new EditText(activity);
        input.setId(View.generateViewId());
        label.setLabelFor(input.getId());
        input.setTextColor(color(R.color.ink));
        input.setHintTextColor(color(R.color.hint));
        input.setTextSize(16);
        input.setHint(hint);
        input.setSingleLine(!multiline);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS : 0));
        input.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setGravity(multiline ? Gravity.TOP | Gravity.START : Gravity.CENTER_VERTICAL | Gravity.START);
        input.setMinHeight(dp(48));
        if (multiline) {
            input.setMinLines(3);
            input.setMaxLines(8);
        }
        GradientDrawable background = new GradientDrawable();
        background.setColor(color(R.color.input));
        background.setCornerRadius(dp(12));
        background.setStroke(dp(1), color(R.color.line));
        input.setBackground(background);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setText(initial);
        form.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return input;
    }

    private TextView addLabel(LinearLayout form, String text) {
        TextView label = caption(text);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setTextColor(color(R.color.ink));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        layout.topMargin = dp(12);
        layout.bottomMargin = dp(6);
        form.addView(label, layout);
        return label;
    }

    private TextView caption(String text) {
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextSize(14);
        label.setTextColor(color(R.color.muted));
        return label;
    }

    private Button action(String text) {
        Button button = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        button.setMinHeight(dp(48));
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setTextColor(color(R.color.action));
        button.setText(text);
        return button;
    }

    private void refreshRating() {
        int half = Math.round(rating.getRating() * 2);
        String text = half == 0 ? "Без оценки" : String.format(RUSSIAN, "%.1f из 5", half / 2f);
        ratingValue.setText(text);
        if (android.os.Build.VERSION.SDK_INT >= 30) rating.setStateDescription(text);
        clearRating.setVisibility(half == 0 ? View.GONE : View.VISIBLE);
    }

    private void refreshDate() {
        boolean hasDate = !readDate.isEmpty();
        date.setText(hasDate ? DISPLAY_DATE.format(LocalDate.parse(readDate)) : "Выбрать дату");
        clearDate.setVisibility(hasDate ? View.VISIBLE : View.GONE);
    }

    private void showDatePicker(LocalDate initial) {
        datePicker = new DatePickerDialog(activity, (picker, year, month, day) -> {
            readDate = LocalDate.of(year, month + 1, day).toString();
            refreshDate();
        }, initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
        datePicker.setOnDismissListener(ignored -> datePicker = null);
        datePicker.show();
    }

    private void save() {
        String enteredTitle = BookStore.trim(title.getText().toString());
        if (enteredTitle.isEmpty()) {
            title.setError("Укажите название книги");
            title.requestFocus();
            return;
        }
        BookStore.SaveResult result;
        try {
            result = BookStore.save(activity, id, wishId, enteredTitle,
                    author.getText().toString(), review.getText().toString(), readDate,
                    Math.round(rating.getRating() * 2));
        } catch (SQLiteException exception) {
            showError("Запись не сохранилась. Попробуйте ещё раз.");
            return;
        }
        if (result == BookStore.SaveResult.DUPLICATE) {
            showError("Книга с таким названием и автором уже есть на полке.");
        } else if (result == BookStore.SaveResult.DELETED) {
            showError("Эту запись уже удалили с полки.");
        } else {
            dialog.dismiss();
            if (onSaved != null) onSaved.run();
        }
    }

    private void showError(String message) {
        saveError.setText(message);
        saveError.setVisibility(View.VISIBLE);
        saveError.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
        scroll.post(() -> scroll.smoothScrollTo(0, saveError.getBottom()));
    }

    private Bundle draft() {
        Bundle state = new Bundle();
        state.putLong("id", id);
        state.putLong("wishId", wishId);
        state.putString("title", title.getText().toString());
        state.putString("author", author.getText().toString());
        state.putString("review", review.getText().toString());
        state.putInt("rating", Math.round(rating.getRating() * 2));
        state.putString("readDate", readDate);
        state.putInt("scroll", scroll.getScrollY());
        EditText focused = title.hasFocus() ? title : author.hasFocus() ? author : review.hasFocus() ? review : null;
        if (focused != null) {
            state.putString("focused", focused == title ? "title" : focused == author ? "author" : "review");
            state.putInt("selectionStart", focused.getSelectionStart());
            state.putInt("selectionEnd", focused.getSelectionEnd());
        }
        if (datePicker != null && datePicker.isShowing()) {
            DatePicker picker = datePicker.getDatePicker();
            state.putString("pendingDate", LocalDate.of(
                    picker.getYear(), picker.getMonth() + 1, picker.getDayOfMonth()).toString());
        }
        return state;
    }

    private void restorePosition(Bundle draft) {
        if (!dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) return;
        EditText focused = switch (draft.getString("focused", "")) {
            case "title" -> title;
            case "author" -> author;
            case "review" -> review;
            default -> null;
        };
        if (focused != null) {
            focused.requestFocus();
            int length = focused.length();
            int start = Math.min(Math.max(0, draft.getInt("selectionStart")), length);
            int end = Math.min(Math.max(start, draft.getInt("selectionEnd")), length);
            focused.setSelection(start, end);
        }
        scroll.scrollTo(0, draft.getInt("scroll"));
        String pendingDate = draft.getString("pendingDate");
        if (pendingDate != null) showDatePicker(LocalDate.parse(pendingDate));
    }

    private int color(int resource) { return activity.getColor(resource); }
    private int dp(int value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }
}
