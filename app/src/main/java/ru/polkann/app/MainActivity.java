package ru.polkann.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.util.Log;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

public final class MainActivity extends NavigationActivity {
    private int CANVAS, PAPER, INK, MUTED, LINE, ACCENT, ACCENT_FILL, LAVENDER, GREEN, GREEN_BG;
    private int INPUT, HINT, ACTION, ON_ACCENT, NEUTRAL_BADGE, ERROR;
    private static final int NONE = 0;
    private static final String SEARCH_TITLE = "search_title";
    private static final String SEARCH_AUTHOR = "search_author";

    static void openSearch(Activity activity, String title, String author) {
        Intent intent = new Intent(activity, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (title != null) intent.putExtra(SEARCH_TITLE, title);
        if (author != null) intent.putExtra(SEARCH_AUTHOR, author);
        NavigationActivity.open(activity, intent);
    }

    private final Catalog catalog = new Catalog();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService searchExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService libraryExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService stocks = Executors.newFixedThreadPool(5);
    private final Map<Integer, Catalog.Edition> editions = new LinkedHashMap<>();
    private final Map<String, ShelfStatus> shelfStatuses = new LinkedHashMap<>();
    private final Set<String> expanded = new HashSet<>();
    private final Collator collator = Collator.getInstance(Locale.forLanguageTag("ru"));

    private ScrollView scroll;
    private ScrollView filterScroll;
    private LinearLayout resultsSection, cards, filters, resultMapPanel;
    private FrameLayout welcome;
    private EditText title, author;
    private CheckBox availableOnly;
    private TextView searchStatus;
    private ProgressBar progress;
    private Button next, listModeButton, mapModeButton, libraryButton, clearLibrary, mapNext, mapAddresses;
    private ImageButton filterToggle;
    private LibraryMap resultMap;
    private TextView mapBookTitle;
    private Button mapShelfAction, mapWishAction;
    private String mapBookKey;
    private List<Book> foundBooks = new ArrayList<>();
    private ValueAnimator filterAnimation;
    private Catalog.Library selectedLibrary;
    private List<LibraryMap.Marker> resultMarkers = new ArrayList<>();
    private Catalog.Query query;
    private Future<?> active;
    private Runnable pendingRender;
    private int generation, nextPage, total;
    private boolean loading, filtersOpen, mapMode, fitResultsMap;
    private String error = "";

    private record ShelfStatus(boolean read, ReadingBook wish) {}

    private static final class Book {
        final String key, title, author;
        final List<Catalog.Edition> editions = new ArrayList<>();
        final Map<String, Branch> branches = new LinkedHashMap<>();

        Book(Catalog.Edition edition) {
            key = edition.group();
            title = edition.work;
            author = edition.author;
        }
    }

    private static final class Copy {
        final Catalog.Edition edition;
        final Catalog.Holding holding;

        Copy(Catalog.Edition edition, Catalog.Holding holding) {
            this.edition = edition;
            this.holding = holding;
        }
    }

    private static final class Branch {
        final Catalog.Library library;
        final List<Copy> copies = new ArrayList<>();
        int available, funded;
        boolean unknownStock, unknownFund;

        Branch(Catalog.Library library) { this.library = library; }

        void add(Catalog.Edition edition, Catalog.Holding holding) {
            copies.add(new Copy(edition, holding));
            if (holding.available == null) unknownStock = true;
            else available += holding.available;
            if (holding.funded == null) unknownFund = true;
            else funded += holding.funded;
        }
    }

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppTheme.wrap(base));
    }

    @Override public void onCreate(Bundle state) {
        AppTheme.apply(this);
        super.onCreate(state);
        CANVAS = getColor(R.color.canvas);
        PAPER = getColor(R.color.paper);
        INK = getColor(R.color.ink);
        MUTED = getColor(R.color.muted);
        LINE = getColor(R.color.line);
        ACCENT = getColor(R.color.accent);
        ACCENT_FILL = getColor(R.color.accent_fill);
        LAVENDER = getColor(R.color.lavender);
        GREEN = getColor(R.color.green);
        GREEN_BG = getColor(R.color.green_bg);
        INPUT = getColor(R.color.input);
        HINT = getColor(R.color.hint);
        ACTION = getColor(R.color.action);
        ON_ACCENT = getColor(R.color.on_accent);
        NEUTRAL_BADGE = getColor(R.color.neutral_badge);
        ERROR = getColor(R.color.error);
        LinearLayout screen = column();
        screen.setBackgroundColor(CANVAS);
        screen.setFocusableInTouchMode(true);

        FrameLayout content = new FrameLayout(this);
        screen.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        welcome = welcomeScreen();
        content.addView(welcome, new FrameLayout.LayoutParams(-1, -1));
        resultsSection = results();
        content.addView(resultsSection, new FrameLayout.LayoutParams(-1, -1));
        screen.addView(searchForm());
        setPage(screen, AppNavigation.Tab.SEARCH);
        screen.requestFocus();

        if (state != null) {
            title.setText(state.getString("title", ""));
            author.setText(state.getString("author", ""));
            int libraryId = state.getInt("library");
            if (libraryId != 0) {
                selectedLibrary = new Catalog.Library(libraryId, state.getString("libraryAddress", ""),
                    state.getString("libraryName", ""), "", Double.NaN, Double.NaN);
                refreshLibraryLabel();
            }
            availableOnly.setChecked(state.getBoolean("available"));
            mapBookKey = state.getString("mapBook");
            mapMode = state.getBoolean("mapMode") && mapBookKey != null;
            if (state.containsKey("searchTitle")) {
                Integer branchId = state.containsKey("searchLibrary") ? state.getInt("searchLibrary") : null;
                startSearch(new Catalog.Query(state.getString("searchTitle", ""),
                    state.getString("searchAuthor", ""), branchId));
            }
            if (state.getBoolean("filtersOpen")) setFilters(true, false);
        } else {
            applySearchIntent(getIntent());
        }
        BookEditor.restore(this, state, this::refreshShelfActions);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applySearchIntent(intent);
    }

    private void applySearchIntent(Intent intent) {
        if (!intent.hasExtra(SEARCH_TITLE) && !intent.hasExtra(SEARCH_AUTHOR)) return;
        title.setText(intent.getStringExtra(SEARCH_TITLE));
        author.setText(intent.getStringExtra(SEARCH_AUTHOR));
        selectedLibrary = null;
        refreshLibraryLabel();
        availableOnly.setChecked(false);
        submit();
    }

    @Override protected void onResume() {
        super.onResume();
        if (AppTheme.recreateIfChanged(this)) return;
        refreshShelfActions();
    }

    private void refreshShelfActions() {
        shelfStatuses.clear();
        if (query != null) queueRender();
    }

    private FrameLayout welcomeScreen() {
        FrameLayout home = new FrameLayout(this);
        LinearLayout brand = column();
        brand.setGravity(Gravity.CENTER_HORIZONTAL);
        brand.setAlpha(.32f);
        ImageView mark = new ImageView(this);
        mark.setBackground(shape(ACCENT_FILL, 14, NONE));
        mark.setImageResource(R.drawable.polka_mark);
        mark.setImageTintList(ColorStateList.valueOf(ON_ACCENT));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        brand.addView(mark, new LinearLayout.LayoutParams(dp(58), dp(58)));
        TextView name = text("Полка", 36, ACTION, false);
        name.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        name.setGravity(Gravity.CENTER);
        add(brand, name, 5);
        home.addView(brand, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        SearchArrows arrows = new SearchArrows(this);
        FrameLayout.LayoutParams arrowsPosition = new FrameLayout.LayoutParams(-1, dp(115), Gravity.BOTTOM);
        arrowsPosition.setMargins(dp(24), 0, dp(24), 0);
        home.addView(arrows, arrowsPosition);
        home.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
            arrows.setVisibility(bottom - top >= dp(300) ? View.VISIBLE : View.INVISIBLE));
        return home;
    }

    private LinearLayout searchForm() {
        LinearLayout dock = column();
        dock.setPadding(dp(3), dp(6), dp(3), dp(8));
        LinearLayout.LayoutParams dockPosition = new LinearLayout.LayoutParams(-1, -2);
        dockPosition.setMargins(dp(10), dp(6), dp(10), dp(8));
        dock.setLayoutParams(dockPosition);

        LinearLayout searchRow = row();
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        title = new EditText(this);
        configureInput(title, "Найти книгу", 160);
        title.setBackground(AppTheme.controlBackground(this, shape(INPUT, 28, LINE)));
        title.setElevation(0);
        title.setStateListAnimator(null);
        title.setPadding(dp(17), 0, dp(17), 0);
        title.setTextSize(22);
        title.setIncludeFontPadding(false);
        title.setSingleLine(true);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        title.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            submit();
            return true;
        });
        filterToggle = iconButton("Фильтры", ACTION, LAVENDER, R.drawable.ic_filters);
        filterToggle.setOnClickListener(v -> setFilters(!filtersOpen, true));
        addSearchIcon(searchRow, filterToggle);
        LinearLayout.LayoutParams titlePosition = new LinearLayout.LayoutParams(0, dp(56), 1);
        titlePosition.setMargins(dp(6), 0, dp(6), 0);
        searchRow.addView(title, titlePosition);
        ImageButton search = iconButton("Найти книги", ON_ACCENT, ACCENT_FILL, R.drawable.ic_search);
        search.setOnClickListener(v -> submit());
        addSearchIcon(searchRow, search);
        dock.addView(searchRow, new LinearLayout.LayoutParams(-1, -2));

        filters = column();
        filters.setPadding(dp(12), dp(12), dp(12), dp(10));
        filters.setBackground(shape(PAPER, 17, LINE));
        filterScroll = new ScrollView(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                android.graphics.Rect visible = new android.graphics.Rect();
                getWindowVisibleDisplayFrame(visible);
                int maximum = Math.min(dp(360), Math.max(dp(80), visible.height() - dp(160)));
                if (View.MeasureSpec.getMode(heightSpec) == View.MeasureSpec.AT_MOST) {
                    maximum = Math.min(maximum, View.MeasureSpec.getSize(heightSpec));
                }
                if (View.MeasureSpec.getMode(heightSpec) != View.MeasureSpec.EXACTLY) {
                    heightSpec = View.MeasureSpec.makeMeasureSpec(maximum, View.MeasureSpec.AT_MOST);
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        filterScroll.setFillViewport(false);
        filterScroll.setVisibility(View.GONE);
        filterScroll.addView(filters);
        LinearLayout.LayoutParams filterPosition = new LinearLayout.LayoutParams(-1, -2);
        filterPosition.topMargin = dp(8);
        dock.addView(filterScroll, filterPosition);
        author = new EditText(this);
        field(filters, author, "Автор", "Фамилия или имя", 100, 0);
        author.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        author.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            submit();
            return true;
        });
        add(filters, text("Библиотека", 13, INK, true), 10);
        libraryButton = button("Выбрать на карте  ↗", false);
        libraryButton.setOnClickListener(v -> showLibraryPicker());
        add(filters, libraryButton, 4);
        clearLibrary = button("Сбросить библиотеку", false);
        clearLibrary.setOnClickListener(v -> {
            selectedLibrary = null;
            refreshLibraryLabel();
        });
        clearLibrary.setVisibility(View.GONE);
        add(filters, clearLibrary, 4);
        Button apply = button("Применить и найти", true);
        apply.setOnClickListener(v -> submit());
        add(filters, apply, 8);
        Button updates = button("Проверить обновления", false);
        updates.setTextSize(13);
        updates.setTextColor(MUTED);
        updates.setBackground(controlBackground(Color.TRANSPARENT, 10, NONE));
        updates.setOnClickListener(v -> AppUpdater.check(this, true));
        add(filters, updates, 2);
        return dock;
    }

    private void addSearchIcon(LinearLayout parent, ImageButton button) {
        LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(dp(56), dp(56));
        parent.addView(button, position);
    }

    private ImageButton iconButton(String description, int foreground, int background, int icon) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(foreground));
        button.setContentDescription(description);
        button.setBackground(controlBackground(background, 28, NONE));
        button.setElevation(0);
        button.setStateListAnimator(null);
        button.setScaleType(ImageView.ScaleType.CENTER);
        return button;
    }

    private void setFilters(boolean open, boolean animate) {
        if (filtersOpen == open) return;
        filtersOpen = open;
        filterToggle.setSelected(open);
        filterToggle.setContentDescription(open ? "Свернуть фильтры" : "Фильтры");
        if (filterAnimation != null) {
            filterAnimation.removeAllListeners();
            filterAnimation.cancel();
        }
        int start = filterScroll.getVisibility() == View.VISIBLE ? filterScroll.getHeight() : 0;
        if (open) filterScroll.setVisibility(View.VISIBLE);
        if (!animate || filterScroll.getWidth() == 0 && !open) {
            setFilterHeight(-2);
            filterScroll.setVisibility(open ? View.VISIBLE : View.GONE);
            filterScroll.setAlpha(1);
            return;
        }
        int width = ((View) filterScroll.getParent()).getWidth() - dp(6);
        filterScroll.measure(View.MeasureSpec.makeMeasureSpec(Math.max(0, width), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int end = open ? filterScroll.getMeasuredHeight() : 0;
        float startAlpha = start == 0 ? 0f : filterScroll.getAlpha();
        setFilterHeight(start);
        filterScroll.setAlpha(startAlpha);
        filterAnimation = ValueAnimator.ofInt(start, end);
        filterAnimation.setDuration(230);
        filterAnimation.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        filterAnimation.addUpdateListener(animation -> {
            setFilterHeight((int) animation.getAnimatedValue());
            float fraction = animation.getAnimatedFraction();
            filterScroll.setAlpha(startAlpha + ((open ? 1f : 0f) - startAlpha) * fraction);
        });
        filterAnimation.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                filterScroll.setVisibility(open ? View.VISIBLE : View.GONE);
                filterScroll.setAlpha(1);
                setFilterHeight(-2);
                filterAnimation = null;
            }
        });
        filterAnimation.start();
    }

    private void setFilterHeight(int height) {
        ViewGroup.LayoutParams layout = filterScroll.getLayoutParams();
        layout.height = height;
        filterScroll.setLayoutParams(layout);
    }

    private LinearLayout results() {
        LinearLayout section = column();
        section.setVisibility(View.GONE);
        section.setPadding(dp(14), dp(7), dp(14), 0);
        LinearLayout modes = row();
        listModeButton = button("Список", false);
        mapModeButton = button("Карта", false);
        mapModeButton.setEnabled(false);
        listModeButton.setOnClickListener(v -> changeMode(false));
        mapModeButton.setOnClickListener(v -> chooseBookForMap());
        modes.addView(listModeButton, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams mapPosition = new LinearLayout.LayoutParams(0, -2, 1);
        mapPosition.leftMargin = dp(6);
        modes.addView(mapModeButton, mapPosition);
        section.addView(modes);

        availableOnly = new CheckBox(this);
        availableOnly.setText("Есть свободные");
        availableOnly.setTextColor(INK);
        availableOnly.setButtonTintList(ColorStateList.valueOf(ACCENT));
        availableOnly.setMinHeight(dp(43));
        availableOnly.setOnCheckedChangeListener((view, enabled) -> queueRender());
        section.addView(availableOnly);
        searchStatus = text("", 13, MUTED, false);
        searchStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(section, searchStatus, 4);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        section.addView(progress, new LinearLayout.LayoutParams(-1, dp(5)));

        scroll = new ScrollView(this);
        LinearLayout resultsBody = column();
        cards = column();
        add(resultsBody, cards, 4);
        next = button("Показать ещё издания  ↓", false);
        next.setOnClickListener(v -> { if (!loading && nextPage > 0) loadPage(nextPage); });
        add(resultsBody, next, 10);
        scroll.addView(resultsBody);
        section.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        resultMapPanel = column();
        mapBookTitle = text("", 19, INK, true);
        add(resultMapPanel, mapBookTitle, 5);
        resultMap = new LibraryMap(this);
        resultMap.setMarkerAction(hits -> chooseMarker(hits, marker -> showResultAt(marker.library.id)));
        LinearLayout.LayoutParams resultMapPosition = new LinearLayout.LayoutParams(-1, 0, 1);
        resultMapPosition.topMargin = dp(6);
        resultMapPanel.addView(mapWithControls(resultMap), resultMapPosition);
        LinearLayout resultMapActions = row();
        mapAddresses = button("Адреса", false);
        mapAddresses.setOnClickListener(v -> listMarkers("Библиотеки со свободными экземплярами",
            resultMarkers, marker -> showResultAt(marker.library.id)));
        resultMapActions.addView(mapAddresses, new LinearLayout.LayoutParams(0, -2, 1));
        mapNext = button("Ещё издания", false);
        mapNext.setOnClickListener(v -> { if (!loading && nextPage > 0) loadPage(nextPage); });
        LinearLayout.LayoutParams nextPosition = new LinearLayout.LayoutParams(0, -2, 1);
        nextPosition.leftMargin = dp(6);
        resultMapActions.addView(mapNext, nextPosition);
        add(resultMapPanel, resultMapActions, 5);
        mapShelfAction = button("", false);
        mapWishAction = wishButton();
        bindBookActions(mapShelfAction, mapWishAction, null);
        add(resultMapPanel, bookActions(mapShelfAction, mapWishAction), 5);
        section.addView(resultMapPanel, new LinearLayout.LayoutParams(-1, 0, 1));
        changeMode(false);
        return section;
    }

    private void changeMode(boolean map) {
        mapMode = map;
        listModeButton.setBackground(controlBackground(map ? PAPER : LAVENDER, 10, map ? LINE : ACCENT));
        listModeButton.setSelected(!map);
        mapModeButton.setBackground(controlBackground(map ? LAVENDER : PAPER, 10, map ? ACCENT : LINE));
        mapModeButton.setSelected(map);
        availableOnly.setVisibility(map ? View.GONE : View.VISIBLE);
        scroll.setVisibility(map ? View.GONE : View.VISIBLE);
        resultMapPanel.setVisibility(map ? View.VISIBLE : View.GONE);
        queueRender();
    }

    private void chooseBookForMap() {
        if (foundBooks.isEmpty()) return;
        List<Book> options = new ArrayList<>(foundBooks);
        String[] labels = new String[options.size()];
        for (int i = 0; i < labels.length; i++) {
            Book book = options.get(i);
            labels[i] = book.title + (book.author.isEmpty() ? "" : "\n" + book.author);
        }
        new AlertDialog.Builder(this).setTitle("Какую книгу показать на карте?")
            .setItems(labels, (dialog, index) -> openBookMap(options.get(index).key))
            .setNegativeButton("Отмена", null).show();
    }

    private void openBookMap(String bookKey) {
        mapBookKey = bookKey;
        fitResultsMap = true;
        changeMode(true);
    }

    private FrameLayout mapWithControls(LibraryMap map) {
        FrameLayout surface = new FrameLayout(this);
        surface.setBackground(shape(PAPER, 13, LINE));
        surface.setClipToOutline(true);
        surface.addView(map, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout controls = column();
        Button plus = button("+", false);
        plus.setContentDescription("Приблизить карту");
        plus.setOnClickListener(v -> map.zoomBy(1));
        controls.addView(plus);
        Button minus = button("−", false);
        minus.setContentDescription("Отдалить карту");
        minus.setOnClickListener(v -> map.zoomBy(-1));
        add(controls, minus, 4);
        FrameLayout.LayoutParams controlsPosition = new FrameLayout.LayoutParams(dp(44), -2, Gravity.TOP | Gravity.RIGHT);
        controlsPosition.setMargins(0, dp(8), dp(8), 0);
        surface.addView(controls, controlsPosition);
        TextView attribution = text("OpenFreeMap · © OpenMapTiles · © OpenStreetMap", 10, INK, false);
        attribution.setPadding(dp(7), dp(4), dp(7), dp(4));
        attribution.setBackgroundColor(PAPER);
        attribution.setOnClickListener(v -> open("https://www.openstreetmap.org/copyright"));
        attribution.setFocusable(true);
        FrameLayout.LayoutParams credit = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.RIGHT);
        surface.addView(attribution, credit);
        return surface;
    }

    private void showLibraryPicker() {
        hideKeyboard();
        Dialog dialog = new Dialog(this);
        LinearLayout panel = column();
        panel.setBackground(shape(CANVAS, 24, NONE));
        panel.setPadding(dp(14), dp(12), dp(14), dp(10));
        LinearLayout toolbar = row();
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.addView(text("Выбрать библиотеку", 22, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        Button close = button("Закрыть", false);
        close.setOnClickListener(v -> dialog.dismiss());
        toolbar.addView(close);
        panel.addView(toolbar);
        TextView status = text("Загружаем библиотеки…", 13, MUTED, false);
        add(panel, status, 5);
        LibraryMap picker = new LibraryMap(this);
        FrameLayout surface = mapWithControls(picker);
        LinearLayout.LayoutParams mapPosition = new LinearLayout.LayoutParams(-1, 0, 1);
        mapPosition.topMargin = dp(8);
        panel.addView(surface, mapPosition);
        Button addresses = button("Список библиотек", false);
        addresses.setEnabled(false);
        add(panel, addresses, 6);
        Consumer<LibraryMap.Marker> select = marker -> {
            selectedLibrary = marker.library;
            refreshLibraryLabel();
            dialog.dismiss();
        };
        picker.setMarkerAction(hits -> chooseMarker(hits, select));
        dialog.setContentView(panel);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(-1, -1);
        }
        loadPickerLibraries(dialog, picker, status, addresses, select);
    }

    private void loadPickerLibraries(Dialog dialog, LibraryMap picker, TextView status,
                                     Button addresses, Consumer<LibraryMap.Marker> select) {
        status.setText("Загружаем библиотеки…");
        addresses.setText("Список библиотек");
        addresses.setEnabled(false);
        libraryExecutor.submit(() -> {
            try {
                List<LibraryMap.Marker> all = new ArrayList<>();
                List<LibraryMap.Marker> markers = new ArrayList<>();
                for (Catalog.Library library : catalog.libraries().values()) {
                    LibraryMap.Marker marker = new LibraryMap.Marker(library, 0);
                    all.add(marker);
                    if (library.onMap()) markers.add(marker);
                }
                ui.post(() -> {
                    if (isDestroyed() || !dialog.isShowing()) return;
                    status.setText("Нажмите на точку, чтобы выбрать библиотеку.");
                    picker.setMarkers(markers, selectedLibrary == null ? null : selectedLibrary.id);
                    picker.post(() -> picker.fit(markers));
                    addresses.setEnabled(true);
                    addresses.setOnClickListener(v -> listMarkers("Выбрать библиотеку", all, select));
                });
            } catch (Exception failed) {
                Log.w("PolkaCatalog", "Library directory unavailable", failed);
                ui.post(() -> {
                    if (isDestroyed() || !dialog.isShowing()) return;
                    status.setText("Каталог не ответил. Проверьте подключение к интернету.");
                    addresses.setText("Повторить");
                    addresses.setEnabled(true);
                    addresses.setOnClickListener(v -> loadPickerLibraries(dialog, picker, status, addresses, select));
                });
            }
        });
    }

    private void chooseMarker(List<LibraryMap.Marker> markers, Consumer<LibraryMap.Marker> action) {
        if (markers.size() == 1) action.accept(markers.get(0));
        else listMarkers("Библиотеки рядом", markers, action);
    }

    private void listMarkers(String heading, List<LibraryMap.Marker> markers, Consumer<LibraryMap.Marker> action) {
        List<LibraryMap.Marker> sorted = new ArrayList<>(markers);
        sorted.sort(Comparator.comparing(marker -> marker.library.address, collator));
        String[] names = new String[sorted.size()];
        for (int i = 0; i < names.length; i++) {
            LibraryMap.Marker marker = sorted.get(i);
            names[i] = libraryLabel(marker.library) + (marker.count > 0 ? "\nСвободно " + marker.count : "");
        }
        new AlertDialog.Builder(this).setTitle(heading)
            .setItems(names, (dialog, index) -> action.accept(sorted.get(index)))
            .setNegativeButton("Закрыть", null).show();
    }

    private String libraryLabel(Catalog.Library library) {
        return library.address + (library.name.isEmpty() ? "" : " · " + library.name);
    }

    private void refreshLibraryLabel() {
        libraryButton.setText(selectedLibrary == null ? "Выбрать на карте  ↗" : libraryLabel(selectedLibrary));
        clearLibrary.setVisibility(selectedLibrary == null ? View.GONE : View.VISIBLE);
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused == null) return;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focused.getWindowToken(), 0);
        focused.clearFocus();
    }

    private void submit() {
        String titleValue = title.getText().toString().trim();
        String authorValue = author.getText().toString().trim();
        if (titleValue.isEmpty() && authorValue.isEmpty()) {
            title.requestFocus();
            title.setError("Введите название книги или автора.");
            return;
        }
        title.setError(null);
        hideKeyboard();
        setFilters(false, true);
        mapBookKey = null;
        mapMode = false;
        startSearch(new Catalog.Query(titleValue, authorValue, selectedLibrary == null ? null : selectedLibrary.id));
    }

    private void startSearch(Catalog.Query nextQuery) {
        query = nextQuery;
        editions.clear();
        shelfStatuses.clear();
        foundBooks = new ArrayList<>();
        mapModeButton.setEnabled(false);
        expanded.clear();
        nextPage = 0;
        total = 0;
        fitResultsMap = true;
        welcome.setVisibility(View.GONE);
        resultsSection.setVisibility(View.VISIBLE);
        changeMode(mapMode);
        loadPage(1);
        scroll.scrollTo(0, 0);
    }


    private void loadPage(int pageNumber) {
        if (active != null) active.cancel(true);
        int request = ++generation;
        Catalog.Query requestedQuery = query;
        loading = true;
        error = "";
        queueRender();
        active = searchExecutor.submit(() -> {
            List<Future<StockResult>> tasks = new ArrayList<>();
            try {
                Catalog.Page page = catalog.search(requestedQuery, pageNumber);
                ui.post(() -> {
                    if (!current(request)) return;
                    for (Catalog.Edition edition : page.editions) editions.putIfAbsent(edition.id, edition);
                    nextPage = page.next;
                    total = page.total;
                    queueRender();
                });
                ExecutorCompletionService<StockResult> responses = new ExecutorCompletionService<>(stocks);
                for (Catalog.Edition edition : page.editions) {
                    if (Thread.currentThread().isInterrupted()) return;
                    tasks.add(responses.submit(() -> {
                        try {
                            return new StockResult(edition.id, catalog.holdings(edition, page));
                        } catch (Exception failed) {
                            return new StockResult(edition.id, null);
                        }
                    }));
                }
                for (int i = 0; i < tasks.size(); i++) {
                    StockResult result = responses.take().get();
                    ui.post(() -> {
                        if (!current(request)) return;
                        Catalog.Edition existing = editions.get(result.id);
                        if (existing != null && (result.holdings != null || existing.holdings == null)) {
                            existing.holdings = result.holdings;
                            existing.failed = result.holdings == null;
                        }
                        queueRender();
                    });
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (Exception failed) {
                Log.w("PolkaCatalog", "Search unavailable", failed);
                ui.post(() -> {
                    if (current(request)) error = "Каталог не ответил. Проверьте подключение и повторите поиск.";
                });
            } finally {
                for (Future<StockResult> task : tasks) task.cancel(true);
                ui.post(() -> {
                    if (!current(request)) return;
                    loading = false;
                    queueRender();
                });
            }
        });
    }

    private static final class StockResult {
        final int id;
        final List<Catalog.Holding> holdings;
        StockResult(int id, List<Catalog.Holding> holdings) {
            this.id = id;
            this.holdings = holdings;
        }
    }

    private boolean current(int request) { return !isDestroyed() && request == generation; }

    private void queueRender() {
        if (pendingRender != null) return;
        pendingRender = () -> {
            pendingRender = null;
            if (!isDestroyed() && query != null) render();
        };
        ui.postDelayed(pendingRender, 48);
    }

    private void render() {
        Map<String, Book> groups = new LinkedHashMap<>();
        int checked = 0;
        for (Catalog.Edition edition : editions.values()) {
            Book book = groups.computeIfAbsent(edition.group(), key -> new Book(edition));
            book.editions.add(edition);
            if (edition.holdings != null) {
                for (Catalog.Holding stock : edition.holdings) {
                    book.branches.computeIfAbsent(stock.library.key, key -> new Branch(stock.library)).add(edition, stock);
                }
            }
            if (edition.holdings != null || edition.failed) checked++;
        }
        List<Book> sorted = new ArrayList<>(groups.values());
        String token = Catalog.normalize(query.title);
        sorted.sort(Comparator.comparingInt((Book book) -> relevance(book.title, token))
            .thenComparing(book -> book.title, collator));
        foundBooks = sorted;
        mapModeButton.setEnabled(!foundBooks.isEmpty());

        boolean freeOnly = availableOnly.isChecked();
        cards.removeAllViews();
        int visible = 0;
        if (mapMode) {
            renderMap(groups.get(mapBookKey));
        } else {
            for (Book book : sorted) {
                List<Branch> branches = new ArrayList<>();
                for (Branch branch : book.branches.values()) if (!freeOnly || branch.available > 0) branches.add(branch);
                if (freeOnly && branches.isEmpty()) continue;
                branches.sort(Comparator.comparingInt((Branch branch) -> branch.available > 0 ? 0 : 1)
                    .thenComparing(branch -> branch.library.address, collator));
                renderBook(book, branches, freeOnly);
                visible++;
            }
        }
        if (!mapMode && visible == 0 && !loading && error.isEmpty()) {
            String message = freeOnly && !editions.isEmpty() ? "Среди проверенных изданий свободных экземпляров нет."
                : nextPage > 0 ? "На этой странице совпадений нет. Можно проверить следующую."
                : "Книги по этому запросу не найдены.";
            add(cards, text(message, 15, MUTED, false), 10);
        }
        List<String> status = new ArrayList<>();
        if (mapMode && !resultMarkers.isEmpty()) status.add("Библиотек со свободными экземплярами: " + resultMarkers.size());
        else if (mapMode && !loading && error.isEmpty()) status.add(nextPage > 0
            ? "На этой странице свободных экземпляров нет. Можно проверить следующую."
            : "Свободных экземпляров для этого запроса нет.");
        else if (!mapMode && !editions.isEmpty()) status.add(freeOnly
            ? "Со свободными экземплярами: " + visible + " из " + groups.size()
            : books(groups.size()) + " · " + editionCount(editions.size()));
        if (nextPage > 0 && total > editions.size()) status.add("В выдаче каталога " + editionCount(total));
        if (loading) status.add(checked < editions.size() ? "Проверка наличия: " + checked + " из " + editions.size() : "Запрашиваем каталог…");
        if (!error.isEmpty()) status.add(error);
        searchStatus.setText(String.join("\n", status));
        searchStatus.setTextColor(error.isEmpty() ? MUTED : ERROR);
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        next.setVisibility(nextPage > 0 ? View.VISIBLE : View.GONE);
        next.setEnabled(!loading);
    }

    static List<LibraryMap.Marker> availableLibraries(Iterable<Catalog.Edition> records) {
        Map<Integer, LibraryMap.Marker> available = new LinkedHashMap<>();
        for (Catalog.Edition edition : records) {
            if (edition.holdings == null) continue;
            for (Catalog.Holding stock : edition.holdings) {
                if (stock.available == null || stock.available < 1) continue;
                LibraryMap.Marker previous = available.get(stock.library.id);
                int count = stock.available + (previous == null ? 0 : previous.count);
                available.put(stock.library.id, new LibraryMap.Marker(stock.library, count));
            }
        }
        return new ArrayList<>(available.values());
    }

    private void renderMap(Book selectedBook) {
        mapBookTitle.setText(selectedBook == null ? "" : selectedBook.title);
        bindBookActions(mapShelfAction, mapWishAction, selectedBook);
        resultMarkers = selectedBook == null ? new ArrayList<>() : availableLibraries(selectedBook.editions);
        List<LibraryMap.Marker> points = new ArrayList<>();
        for (LibraryMap.Marker marker : resultMarkers) if (marker.library.onMap()) points.add(marker);
        resultMap.setMarkers(points, null);
        mapAddresses.setVisibility(resultMarkers.isEmpty() ? View.GONE : View.VISIBLE);
        mapNext.setVisibility(nextPage > 0 ? View.VISIBLE : View.GONE);
        mapNext.setEnabled(!loading);
        if (fitResultsMap && !loading && !points.isEmpty()) {
            fitResultsMap = false;
            resultMap.post(() -> resultMap.fit(points));
        }
    }

    private void showResultAt(int libraryId) {
        Catalog.Library library = null;
        Map<String, Integer> available = new LinkedHashMap<>();
        for (Catalog.Edition edition : editions.values()) {
            if (edition.holdings == null || !edition.group().equals(mapBookKey)) continue;
            for (Catalog.Holding stock : edition.holdings) {
                if (stock.library.id != libraryId || stock.available == null || stock.available < 1) continue;
                library = stock.library;
                available.merge(edition.work, stock.available, Integer::sum);
            }
        }
        if (library == null) return;
        StringBuilder message = new StringBuilder();
        for (Map.Entry<String, Integer> book : available.entrySet()) {
            if (message.length() > 0) message.append("\n\n");
            message.append(book.getKey()).append("\nСвободно ").append(book.getValue());
        }
        new AlertDialog.Builder(this).setTitle(libraryLabel(library)).setMessage(message.toString())
            .setPositiveButton("Закрыть", null).show();
    }

    private void renderBook(Book book, List<Branch> branches, boolean freeOnly) {
        LinearLayout card = column();
        card.setBackground(shape(PAPER, 17, LINE));
        card.setPadding(dp(13), dp(13), dp(13), dp(8));
        TextView heading = text(book.title, 24, INK, false);
        heading.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        markHeading(heading);
        card.addView(heading);
        if (!book.author.isEmpty()) add(card, text(book.author, 13, MUTED, false), 4);

        Button shelfAction = button("", false);
        Button wishAction = wishButton();
        bindBookActions(shelfAction, wishAction, book);
        add(card, bookActions(shelfAction, wishAction), 8);

        String editionsKey = "editions/" + book.key;
        Button editionsButton = disclosure(editionCount(book.editions.size()), editionsKey);
        add(card, editionsButton, 3);
        if (expanded.contains(editionsKey)) {
            for (Catalog.Edition edition : book.editions) add(card, editionLink(edition), 0);
        }

        String branchesKey = "branches/" + book.key;
        int limit = expanded.contains(branchesKey) ? branches.size() : Math.min(3, branches.size());
        for (int i = 0; i < limit; i++) renderBranch(card, book, branches.get(i), freeOnly);
        if (branches.size() > 3) {
            add(card, disclosure(expanded.contains(branchesKey) ? "Свернуть адреса" :
                "Все адреса (" + branches.size() + ")", branchesKey), 0);
        }

        boolean pending = false;
        boolean failed = false;
        for (Catalog.Edition edition : book.editions) {
            pending |= edition.holdings == null && !edition.failed;
            failed |= edition.failed;
        }
        if (pending && loading) add(card, text("Проверяем филиалы…", 13, MUTED, false), 7);
        else if (failed || pending) add(card, text("Часть данных о филиалах недоступна.", 13, MUTED, false), 7);
        else if (branches.isEmpty()) add(card, text("Каталог не указал филиалы для этих изданий.", 13, MUTED, false), 7);
        add(cards, card, 10);
    }

    private LinearLayout bookActions(Button shelfAction, Button wishAction) {
        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.addView(shelfAction, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams wishPosition = new LinearLayout.LayoutParams(0, -2, 1);
        wishPosition.setMarginStart(dp(6));
        actions.addView(wishAction, wishPosition);
        return actions;
    }

    private Button wishButton() {
        Button wish = button("", false);
        wish.setBackground(controlBackground(LAVENDER, 10, NONE));
        return wish;
    }

    private void bindBookActions(Button shelfAction, Button wishAction, Book book) {
        if (book == null) {
            shelfAction.setVisibility(View.GONE);
            wishAction.setVisibility(View.GONE);
            return;
        }
        ShelfStatus status = shelfStatuses.computeIfAbsent(book.key, key -> {
            boolean read = BookStore.findRead(this, book.title, book.author) != null;
            return new ShelfStatus(read, read ? null : BookStore.findWish(this, book.title, book.author));
        });
        shelfAction.setVisibility(View.VISIBLE);
        shelfAction.setText(status.read() ? "На полке" : "Я прочитал");
        shelfAction.setOnClickListener(v -> {
            ReadingBook existing = BookStore.findRead(this, book.title, book.author);
            ReadingBook wish = existing == null ? BookStore.findWish(this, book.title, book.author) : null;
            if (wish != null) BookEditor.openWish(this, wish, this::refreshShelfActions);
            else BookEditor.open(this, existing, book.title, book.author, this::refreshShelfActions);
        });
        WishActions.bind(this, wishAction, book.title, book.author,
            status.read(), status.wish(), this::refreshShelfActions);
    }

    private void renderBranch(LinearLayout card, Book book, Branch branch, boolean freeOnly) {
        View divider = new View(this);
        divider.setBackgroundColor(LINE);
        card.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        String key = "branch/" + book.key + "/" + branch.library.key;
        LinearLayout detail = column();
        detail.setPadding(0, dp(6), 0, dp(8));
        Button button = disclosure(branch.library.address.isEmpty() ? "Адрес не указан" : branch.library.address, key);
        button.setTextColor(INK);
        detail.addView(button);
        if (!branch.library.district.isEmpty()) detail.addView(text(branch.library.district, 12, MUTED, false));
        String badgeText = branch.available > 0 ? "Свободно " + (branch.unknownStock ? "≥ " : "") + branch.available :
            branch.unknownStock ? "Наличие уточняется" : "Свободных нет";
        TextView badge = text(badgeText, 13, branch.available > 0 ? GREEN : MUTED, true);
        badge.setPadding(dp(8), dp(4), dp(8), dp(4));
        badge.setBackground(shape(branch.available > 0 ? GREEN_BG : NEUTRAL_BADGE, 7, NONE));
        LinearLayout stats = row();
        stats.setGravity(Gravity.CENTER_VERTICAL);
        stats.addView(badge);
        if (!branch.unknownFund) {
            TextView fund = text("В фонде " + branch.funded, 12, MUTED, false);
            fund.setPadding(dp(8), 0, 0, 0);
            stats.addView(fund);
        }
        add(detail, stats, 5);
        if (expanded.contains(key)) {
            for (Copy copy : branch.copies) {
                if (freeOnly && (copy.holding.available == null || copy.holding.available == 0)) continue;
                add(detail, editionLink(copy.edition), 2);
                String status = copy.holding.available == null ? "Нет данных о наличии" : "Свободно " + copy.holding.available;
                if (!copy.holding.timestamp.isEmpty()) status += " · " + copy.holding.timestamp;
                detail.addView(text(status, 12, MUTED, false));
            }
        }
        card.addView(detail);
    }

    private Button disclosure(String label, String key) {
        Button button = button(label + (expanded.contains(key) ? "  ▾" : "  ›"), false);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setPadding(0, 0, dp(6), 0);
        button.setBackground(controlBackground(Color.TRANSPARENT, 8, NONE));
        button.setOnClickListener(view -> {
            if (!expanded.remove(key)) expanded.add(key);
            render();
        });
        return button;
    }

    private Button editionLink(Catalog.Edition edition) {
        List<String> parts = new ArrayList<>();
        if (!edition.publisher.isEmpty()) parts.add(edition.publisher);
        if (!edition.year.isEmpty()) parts.add(edition.year);
        Button link = button((parts.isEmpty() ? edition.title : String.join(" · ", parts)) + " ↗", false);
        link.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        link.setOnClickListener(v -> open(Catalog.ORIGIN + "/card/1/" + edition.id));
        return link;
    }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException ignored) {
            android.widget.Toast.makeText(this, "Браузер недоступен", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void field(LinearLayout parent, EditText view, String label, String hint, int limit, int margin) {
        TextView caption = text(label, 13, INK, true);
        view.setId(View.generateViewId());
        caption.setLabelFor(view.getId());
        add(parent, caption, margin);
        configureInput(view, hint, limit);
        add(parent, view, 4);
    }

    private void configureInput(EditText view, String hint, int limit) {
        view.setTextColor(INK);
        view.setHintTextColor(HINT);
        view.setTextSize(15);
        view.setHint(hint);
        view.setSingleLine(true);
        view.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        view.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        view.setMinHeight(dp(47));
        view.setPadding(dp(11), dp(7), dp(11), dp(7));
        view.setBackground(AppTheme.controlBackground(this, shape(INPUT, 10, LINE)));
    }

    private LinearLayout column() {
        LinearLayout result = new LinearLayout(this);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private LinearLayout row() { return new LinearLayout(this); }

    private void add(LinearLayout layout, View view, int top) {
        LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(-1, -2);
        position.topMargin = dp(top);
        layout.addView(view, position);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button button(String label, boolean primary) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(14);
        button.setTextColor(primary ? ON_ACCENT : ACTION);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setPadding(dp(10), dp(5), dp(10), dp(5));
        button.setMinHeight(dp(primary ? 49 : 44));
        button.setStateListAnimator(null);
        button.setBackground(controlBackground(primary ? ACCENT_FILL : PAPER, 10, primary ? NONE : LINE));
        return button;
    }

    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable drawing = new GradientDrawable();
        drawing.setColor(color);
        drawing.setCornerRadius(dp(radius));
        if (stroke != NONE) drawing.setStroke(dp(1), stroke);
        return drawing;
    }

    private android.graphics.drawable.Drawable controlBackground(int color, int radius, int stroke) {
        return AppTheme.controlBackground(this, shape(color, radius, stroke));
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private static void markHeading(TextView view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) view.setAccessibilityHeading(true);
    }

    private static int relevance(String title, String query) {
        String normal = Catalog.normalize(title);
        if (query.isEmpty() || normal.equals(query)) return 0;
        if (normal.startsWith(query)) return 1;
        return normal.contains(query) ? 2 : 3;
    }

    private static String editionCount(int number) { return number + " " + plural(number, "издание", "издания", "изданий"); }
    private static String books(int number) { return number + " " + plural(number, "книга", "книги", "книг"); }

    private static String plural(int number, String one, String few, String many) {
        if (number % 100 >= 11 && number % 100 <= 14) return many;
        if (number % 10 == 1) return one;
        return number % 10 >= 2 && number % 10 <= 4 ? few : many;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("title", title.getText().toString());
        state.putString("author", author.getText().toString());
        if (selectedLibrary != null) {
            state.putInt("library", selectedLibrary.id);
            state.putString("libraryAddress", selectedLibrary.address);
            state.putString("libraryName", selectedLibrary.name);
        }
        state.putBoolean("available", availableOnly.isChecked());
        state.putBoolean("mapMode", mapMode);
        state.putString("mapBook", mapBookKey);
        state.putBoolean("filtersOpen", filtersOpen);
        if (query != null) {
            state.putString("searchTitle", query.title);
            state.putString("searchAuthor", query.author);
            if (query.libraryId != null) state.putInt("searchLibrary", query.libraryId);
        }
        BookEditor.saveState(this, state);
        super.onSaveInstanceState(state);
    }

    @Override public void onBackPressed() {
        if (filtersOpen) {
            hideKeyboard();
            setFilters(false, true);
        } else {
            super.onBackPressed();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        AppUpdater.onActivityResult(this, requestCode);
    }

    @Override protected void onDestroy() {
        BookEditor.close(this);
        AppUpdater.onDestroy(this);
        generation++;
        if (filterAnimation != null) filterAnimation.cancel();
        ui.removeCallbacksAndMessages(null);
        searchExecutor.shutdownNow();
        libraryExecutor.shutdownNow();
        stocks.shutdownNow();
        super.onDestroy();
    }
}
