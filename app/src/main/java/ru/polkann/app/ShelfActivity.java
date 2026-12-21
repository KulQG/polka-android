package ru.polkann.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class ShelfActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final Typeface SERIF = Typeface.create("serif", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Locale RU = new Locale("ru");
    private static final DateTimeFormatter READING_DATE = DateTimeFormatter.ofPattern("d MMMM uuuu", RU);

    private final ArrayList<ReadingBook> books = new ArrayList<>();
    private TextView counter;
    private RackIcon modeIcon;
    private FrameLayout content;
    private LinearLayout empty;
    private ShelfRack rack;
    private ListView list;
    private BookRows adapter;
    private boolean listMode;
    private boolean loaded;
    private Dialog activeDetail;
    private long activeBookId;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppTheme.wrap(base));
    }

    @Override protected void onCreate(Bundle state) {
        AppTheme.apply(this);
        super.onCreate(state);
        listMode = getPreferences(MODE_PRIVATE).getBoolean("reading_list", false);
        buildPage();
        refreshBooks();
        if (state != null) {
            list.setSelectionFromTop(state.getInt("list_position"), state.getInt("list_offset"));
            long openBook = state.getLong("open_book");
            for (ReadingBook book : books) {
                if (book.id == openBook) {
                    showDetail(book);
                    break;
                }
            }
        }
        BookEditor.restore(this, state, this::refreshBooks);
        AppUpdater.check(this, false);
    }

    @Override protected void onResume() {
        super.onResume();
        if (AppTheme.recreateIfChanged(this)) return;
        refreshBooks();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("list_position", list.getFirstVisiblePosition());
        View first = list.getChildAt(0);
        state.putInt("list_offset", first == null ? 0 : first.getTop());
        state.putLong("open_book", activeBookId);
        BookEditor.saveState(this, state);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        AppUpdater.onActivityResult(this, requestCode);
    }

    @Override protected void onDestroy() {
        if (activeDetail != null) activeDetail.dismiss();
        BookEditor.close(this);
        AppUpdater.onDestroy(this);
        super.onDestroy();
    }

    private void buildPage() {
        LinearLayout page = column();
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{color(R.color.paper), color(R.color.canvas)}));

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(18), dp(12), dp(12), 0);
        TextView title = label("Моя полка", 39, R.color.ink, SERIF);
        title.setSingleLine();
        title.setAutoSizeTextTypeUniformWithConfiguration(21, 39, 1, TypedValue.COMPLEX_UNIT_SP);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) title.setAccessibilityHeading(true);
        heading.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1f));
        RackIcon preferences = new RackIcon(RackIcon.GEAR);
        preferences.setContentDescription("Настройки");
        preferences.setOnClickListener(view -> showSettings());
        heading.addView(preferences, new LinearLayout.LayoutParams(dp(48), dp(48)));
        page.addView(heading, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout metadata = new LinearLayout(this);
        metadata.setGravity(Gravity.CENTER_VERTICAL);
        metadata.setPadding(dp(20), 0, dp(13), 0);
        counter = label("", 21, R.color.ink, SERIF);
        counter.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        metadata.addView(counter, new LinearLayout.LayoutParams(0, WRAP, 1f));
        modeIcon = new RackIcon(RackIcon.LIST);
        modeIcon.setOnClickListener(view -> {
            listMode = !listMode;
            getPreferences(MODE_PRIVATE).edit().putBoolean("reading_list", listMode).apply();
            updateDisplay();
        });
        metadata.addView(modeIcon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        page.addView(metadata, new LinearLayout.LayoutParams(MATCH, WRAP));

        content = new FrameLayout(this);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        rack = new ShelfRack(this, night, this::showDetail);
        content.addView(rack, new FrameLayout.LayoutParams(MATCH, MATCH));

        list = new ListView(this);
        list.setDivider(null);
        list.setClipToPadding(false);
        list.setPadding(dp(16), dp(3), dp(16), dp(4));
        adapter = new BookRows();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, index, id) -> showDetail(books.get(index)));
        content.addView(list, new FrameLayout.LayoutParams(MATCH, MATCH));

        empty = column();
        empty.setPadding(dp(24), dp(12), dp(24), dp(30));
        empty.setGravity(Gravity.CENTER);
        RackIcon ornament = new RackIcon(RackIcon.EMPTY);
        ornament.setBackground(shape(color(R.color.lavender), 25));
        LinearLayout.LayoutParams emblem = new LinearLayout.LayoutParams(dp(67), dp(67));
        emblem.bottomMargin = dp(15);
        empty.addView(ornament, emblem);
        TextView emptyTitle = label("Здесь будут ваши книги", 25, R.color.ink, SERIF);
        emptyTitle.setGravity(Gravity.CENTER);
        empty.addView(emptyTitle, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView emptyText = label("Добавьте прочитанную книгу, оценку или отзыв.", 15, R.color.muted, Typeface.DEFAULT);
        emptyText.setGravity(Gravity.CENTER);
        addBelow(empty, emptyText, WRAP, 7);
        content.addView(empty, new FrameLayout.LayoutParams(MATCH, MATCH));
        page.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        LinearLayout footer = column();
        footer.setPadding(dp(18), dp(6), dp(18), dp(9));
        TextView add = action("+ Добавить книгу", true, false);
        add.setTypeface(SERIF);
        add.setTextSize(21);
        add.setOnClickListener(view -> BookEditor.open(this, null, null, null, this::refreshBooks));
        footer.addView(add, new LinearLayout.LayoutParams(MATCH, dp(53)));
        page.addView(footer, new LinearLayout.LayoutParams(MATCH, WRAP));
        page.addView(AppNavigation.create(this, AppNavigation.Tab.SHELF), new LinearLayout.LayoutParams(MATCH, WRAP));
        setContentView(page);
    }

    private void showSettings() {
        new AlertDialog.Builder(this).setTitle("Настройки")
                .setItems(new String[]{"Оформление", "Проверить обновления"}, (dialog, choice) -> {
                    if (choice == 0) AppTheme.showPicker(this);
                    else AppUpdater.check(this, true);
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private void refreshBooks() {
        List<ReadingBook> stored = BookStore.list(this);
        if (loaded && sameBooks(stored)) return;
        loaded = true;
        books.clear();
        books.addAll(stored);
        rack.setBooks(books);
        adapter.notifyDataSetChanged();
        updateDisplay();
    }

    private boolean sameBooks(List<ReadingBook> stored) {
        if (stored.size() != books.size()) return false;
        for (int i = 0; i < books.size(); i++) {
            ReadingBook saved = stored.get(i);
            ReadingBook displayed = books.get(i);
            if (saved.id != displayed.id || saved.ratingHalf != displayed.ratingHalf
                    || !Objects.equals(saved.title, displayed.title)
                    || !Objects.equals(saved.author, displayed.author)
                    || !Objects.equals(saved.review, displayed.review)
                    || !Objects.equals(saved.readDate, displayed.readDate)) return false;
        }
        return true;
    }

    private void updateDisplay() {
        int count = books.size();
        int last = count % 10;
        int lastTwo = count % 100;
        String unit = lastTwo >= 11 && lastTwo <= 14 ? "книг"
                : last == 1 ? "книга" : last >= 2 && last <= 4 ? "книги" : "книг";
        counter.setText(count + " " + unit);
        empty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        rack.setVisibility(count > 0 && !listMode ? View.VISIBLE : View.GONE);
        list.setVisibility(count > 0 && listMode ? View.VISIBLE : View.GONE);
        modeIcon.setVisibility(count == 0 ? View.INVISIBLE : View.VISIBLE);
        modeIcon.setSymbol(listMode ? RackIcon.RACK : RackIcon.LIST);
        modeIcon.setContentDescription(listMode ? "Показать стеллаж" : "Показать список");
    }

    private void showDetail(ReadingBook book) {
        if (activeDetail != null) activeDetail.dismiss();
        Dialog dialog = new Dialog(this);
        activeDetail = dialog;
        activeBookId = book.id;
        dialog.setOnDismissListener(ignored -> {
            if (activeDetail == dialog) {
                activeDetail = null;
                activeBookId = 0;
            }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.setBackground(shape(color(R.color.paper), 24));
        scroll.setClipToOutline(true);

        LinearLayout card = column();
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        LinearLayout hero = new LinearLayout(this);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(dp(12), dp(13), dp(12), dp(13));
        hero.setBackground(shape(color(R.color.canvas), 17));
        hero.addView(new BindingPreview(book), new LinearLayout.LayoutParams(dp(52), dp(193)));
        LinearLayout info = column();
        LinearLayout.LayoutParams infoLayout = new LinearLayout.LayoutParams(0, WRAP, 1f);
        infoLayout.leftMargin = dp(15);
        hero.addView(info, infoLayout);
        TextView title = label(book.title, 26, R.color.ink, SERIF);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) title.setAccessibilityHeading(true);
        info.addView(title, new LinearLayout.LayoutParams(MATCH, WRAP));
        if (!TextUtils.isEmpty(book.author)) {
            addBelow(info, label(book.author, 15, R.color.muted, Typeface.DEFAULT), WRAP, 5);
        }
        if (book.ratingHalf > 0) {
            RatingStars stars = new RatingStars(book.ratingHalf);
            LinearLayout.LayoutParams rating = new LinearLayout.LayoutParams(dp(102), dp(18));
            rating.topMargin = dp(12);
            info.addView(stars, rating);
            addBelow(info, label(ratingText(book.ratingHalf) + " из 5", 13, R.color.muted, MEDIUM), WRAP, 3);
        } else {
            addBelow(info, label("Без оценки", 13, R.color.muted, MEDIUM), WRAP, 11);
        }

        card.addView(hero, new LinearLayout.LayoutParams(MATCH, WRAP));
        if (!TextUtils.isEmpty(book.readDate)) {
            String date = book.readDate;
            try {
                date = LocalDate.parse(date).format(READING_DATE);
            } catch (DateTimeParseException ignored) {
                // Older saved labels can still be displayed as entered.
            }
            addBelow(card, label("Дата чтения · " + date, 14, R.color.muted, MEDIUM), WRAP, 13);
        }
        if (!TextUtils.isEmpty(book.review)) {
            addBelow(card, label("Мой отзыв", 23, R.color.ink, SERIF), WRAP, 17);
            TextView review = label(book.review, 16, R.color.ink, Typeface.DEFAULT);
            review.setTextIsSelectable(true);
            review.setLineSpacing(dp(2), 1.08f);
            addBelow(card, review, WRAP, 4);
        }

        TextView edit = action("Редактировать", true, false);
        edit.setOnClickListener(view -> {
            dialog.dismiss();
            BookEditor.open(this, book, null, null, this::refreshBooks);
        });
        addBelow(card, edit, dp(48), 19);

        TextView find = action("Найти в каталоге", false, false);
        find.setOnClickListener(view -> {
            dialog.dismiss();
            MainActivity.openSearch(this, book.title, book.author);
        });
        addBelow(card, find, dp(48), 7);

        LinearLayout bottom = new LinearLayout(this);
        TextView remove = action("Удалить", false, true);
        remove.setOnClickListener(view -> confirmDelete(book, dialog));
        bottom.addView(remove, new LinearLayout.LayoutParams(0, dp(48), 1f));
        TextView close = action("Закрыть", false, false);
        close.setOnClickListener(view -> dialog.dismiss());
        LinearLayout.LayoutParams closeLayout = new LinearLayout.LayoutParams(0, dp(48), 1f);
        closeLayout.leftMargin = dp(7);
        bottom.addView(close, closeLayout);
        addBelow(card, bottom, WRAP, 7);
        scroll.addView(card, new ScrollView.LayoutParams(MATCH, WRAP));

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(scroll);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(dp(520), getResources().getDisplayMetrics().widthPixels - dp(28));
            window.setLayout(Math.max(1, width), WRAP);
        }
    }

    private void confirmDelete(ReadingBook book, Dialog detail) {
        new AlertDialog.Builder(this)
                .setTitle("Удалить книгу?")
                .setMessage("«" + book.title + "» будет удалена с полки вместе с оценкой и отзывом.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", (dialog, which) -> {
                    if (BookStore.delete(this, book.id)) {
                        detail.dismiss();
                        refreshBooks();
                    } else {
                        Toast.makeText(this, "Не удалось удалить книгу", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private static String ratingText(int half) {
        return half / 2 + (half % 2 == 0 ? "" : ",5");
    }

    private void addBelow(LinearLayout parent, View child, int height, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, height);
        params.topMargin = dp(margin);
        parent.addView(child, params);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView label(String text, int size, int hue, Typeface typeface) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color(hue));
        view.setTypeface(typeface);
        return view;
    }

    private TextView action(String text, boolean primary, boolean danger) {
        Button view = new Button(this);
        view.setText(text);
        view.setAllCaps(false);
        view.setTypeface(MEDIUM);
        view.setTextSize(15);
        view.setTextColor(color(primary ? R.color.on_accent : danger ? R.color.error : R.color.action));
        view.setStateListAnimator(null);
        view.setGravity(Gravity.CENTER);
        view.setFocusable(true);
        view.setPadding(dp(9), 0, dp(9), 0);
        int surface = primary ? color(R.color.accent) : color(danger ? R.color.canvas : R.color.lavender);
        view.setBackground(ripple(surface, 25));
        return view;
    }

    private RippleDrawable ripple(int surface, int rounding) {
        return new RippleDrawable(ColorStateList.valueOf(0x24a88bff),
                shape(surface, rounding), shape(Color.WHITE, rounding));
    }

    private GradientDrawable shape(int hue, int rounding) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(hue);
        shape.setCornerRadius(dp(rounding));
        return shape;
    }

    private int color(int resource) {
        return getColor(resource);
    }

    private int dp(float amount) {
        return Math.round(amount * getResources().getDisplayMetrics().density);
    }

    private final class BookRows extends BaseAdapter {
        @Override public int getCount() { return books.size(); }
        @Override public ReadingBook getItem(int position) { return books.get(position); }
        @Override public long getItemId(int position) { return getItem(position).id; }
        @Override public boolean hasStableIds() { return true; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            BookRow row = recycled instanceof BookRow ? (BookRow) recycled : new BookRow();
            row.bind(getItem(position));
            return row;
        }
    }

    private final class BookRow extends LinearLayout {
        private final View stripe;
        private final TextView name;
        private final TextView author;
        private final TextView rating;

        BookRow() {
            super(ShelfActivity.this);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(68));
            setPadding(dp(13), dp(8), dp(13), dp(8));
            stripe = new View(ShelfActivity.this);
            addView(stripe, new LinearLayout.LayoutParams(dp(5), dp(37)));
            LinearLayout text = column();
            LinearLayout.LayoutParams textLayout = new LinearLayout.LayoutParams(0, WRAP, 1f);
            textLayout.leftMargin = dp(11);
            addView(text, textLayout);
            name = label("", 19, R.color.ink, SERIF);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            text.addView(name);
            author = label("", 13, R.color.muted, Typeface.DEFAULT);
            author.setMaxLines(1);
            author.setEllipsize(TextUtils.TruncateAt.END);
            text.addView(author);
            rating = label("", 14, R.color.action, MEDIUM);
            LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(WRAP, WRAP);
            right.leftMargin = dp(10);
            addView(rating, right);
        }

        void bind(ReadingBook book) {
            name.setText(book.title);
            author.setText(book.author);
            author.setVisibility(TextUtils.isEmpty(book.author) ? View.GONE : View.VISIBLE);
            rating.setText(book.ratingHalf == 0 ? "" : "★ " + ratingText(book.ratingHalf));
            stripe.setBackground(shape(SpineRenderer.clothColor(book.title, book.author), 3));
        }
    }

    private final class BindingPreview extends View {
        private final ReadingBook book;
        private final RectF bounds = new RectF();

        BindingPreview(ReadingBook book) {
            super(ShelfActivity.this);
            this.book = book;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            bounds.set(0, 0, getWidth(), getHeight());
            SpineRenderer.draw(canvas, bounds, book.title, book.author);
        }
    }

    private final class RatingStars extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path star = new Path();
        private final int rating;

        RatingStars(int rating) {
            super(ShelfActivity.this);
            this.rating = rating;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            for (int point = 0; point < 10; point++) {
                double angle = Math.PI * point / 5 - Math.PI / 2;
                float radius = point % 2 == 0 ? 8 : 3.65f;
                float x = 9 + (float) Math.cos(angle) * radius;
                float y = 9 + (float) Math.sin(angle) * radius;
                if (point == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.save();
            canvas.scale(getWidth() / 102f, getHeight() / 18f);
            for (int index = 0; index < 5; index++) {
                paint.setColor(color(R.color.line));
                canvas.drawPath(star, paint);
                int filled = rating - 2 * index;
                if (filled > 0) {
                    canvas.save();
                    canvas.clipRect(0, 0, filled == 1 ? 9 : 18, 18);
                    paint.setColor(color(R.color.action));
                    canvas.drawPath(star, paint);
                    canvas.restore();
                }
                canvas.translate(21, 0);
            }
            canvas.restore();
        }
    }

    private final class RackIcon extends View {
        static final int GEAR = 0;
        static final int LIST = 1;
        static final int RACK = 2;
        static final int EMPTY = 3;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private int symbol;

        RackIcon(int symbol) {
            super(ShelfActivity.this);
            this.symbol = symbol;
            if (symbol == EMPTY) {
                setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            } else {
                setFocusable(true);
                setBackground(ripple(Color.TRANSPARENT, 24));
            }
        }

        void setSymbol(int next) {
            symbol = next;
            invalidate();
        }

        @Override public CharSequence getAccessibilityClassName() {
            return symbol == EMPTY ? super.getAccessibilityClassName() : Button.class.getName();
        }

        @Override protected void onDraw(Canvas canvas) {
            int side = dp(symbol == EMPTY ? 35 : 23);
            canvas.save();
            canvas.translate((getWidth() - side) / 2f, (getHeight() - side) / 2f);
            canvas.scale(side / 24f, side / 24f);
            paint.setColor(color(symbol == GEAR ? R.color.ink : R.color.action));
            paint.setStrokeWidth(1.65f);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            if (symbol == GEAR) {
                path.reset();
                for (int tooth = 0; tooth < 8; tooth++) {
                    for (int corner = 0; corner < 4; corner++) {
                        double angle = (tooth + (corner - 1.5) * .22) * Math.PI / 4;
                        float radius = corner == 0 || corner == 3 ? 8.15f : 10.1f;
                        float x = 12 + (float) Math.cos(angle) * radius;
                        float y = 12 + (float) Math.sin(angle) * radius;
                        if (tooth == 0 && corner == 0) path.moveTo(x, y); else path.lineTo(x, y);
                    }
                }
                path.close();
                canvas.drawPath(path, paint);
                canvas.drawCircle(12, 12, 3.5f, paint);
            } else if (symbol == LIST) {
                for (int y = 6; y <= 18; y += 6) {
                    canvas.drawPoint(3, y, paint);
                    canvas.drawLine(7, y, 21, y, paint);
                }
            } else if (symbol == RACK) {
                canvas.drawRoundRect(3, 3, 21, 21, 1, 1, paint);
                canvas.drawLine(3, 12, 21, 12, paint);
                canvas.drawLine(10, 4, 10, 12, paint);
                canvas.drawLine(15, 13, 15, 21, paint);
            } else {
                path.reset();
                path.moveTo(12, 6);
                path.cubicTo(9, 3.5f, 5, 3.5f, 2, 4.7f);
                path.lineTo(2, 19.5f);
                path.cubicTo(6, 18, 9.5f, 18, 12, 20.5f);
                path.cubicTo(14.5f, 18, 18, 18, 22, 19.5f);
                path.lineTo(22, 4.7f);
                path.cubicTo(19, 3.5f, 15, 3.5f, 12, 6);
                path.lineTo(12, 20.5f);
                canvas.drawPath(path, paint);
                canvas.drawLine(5, 8.5f, 8.5f, 8.5f, paint);
                canvas.drawLine(5, 12, 8.5f, 12, paint);
                canvas.drawLine(15.5f, 8.5f, 19, 8.5f, paint);
            }
            canvas.restore();
        }
    }
}
