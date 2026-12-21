package ru.polkann.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** The app-private, device-local reading diary. */
public final class BookStore extends SQLiteOpenHelper {
    private static final String TABLE = "reading_books";
    private static final String[] BOOK_COLUMNS = {"id", "title", "author", "review", "read_date", "rating_half"};
    private static final String ID_CLAUSE = "id = ?";
    private static final Pattern WORD_SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}\\p{M}]+");
    private static final Pattern EDGE_SPACES = Pattern.compile("^[\\p{Z}\\s]+|[\\p{Z}\\s]+$");
    private static BookStore instance;

    enum SaveResult { SAVED, DUPLICATE, DELETED }

    private BookStore(Context context) {
        super(context, "reading-diary.db", null, 1);
    }

    private static synchronized BookStore forContext(Context context) {
        if (instance == null) instance = new BookStore(context.getApplicationContext());
        return instance;
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "title TEXT NOT NULL, author TEXT NOT NULL, review TEXT NOT NULL, "
                + "read_date TEXT NOT NULL, rating_half INTEGER NOT NULL CHECK (rating_half BETWEEN 0 AND 10), "
                + "title_key TEXT NOT NULL, author_key TEXT NOT NULL, UNIQUE (title_key, author_key))");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unsupported diary database version " + oldVersion);
    }

    public static List<ReadingBook> list(Context context) {
        List<ReadingBook> books = new ArrayList<>();
        SQLiteDatabase db = forContext(context).getReadableDatabase();
        try (Cursor cursor = db.query(TABLE, BOOK_COLUMNS, null, null, null, null, "id ASC")) {
            while (cursor.moveToNext()) books.add(readBook(cursor));
        }
        return books;
    }

    public static ReadingBook find(Context context, String title, String author) {
        return find(forContext(context).getReadableDatabase(), normalized(title), normalized(author));
    }

    private static ReadingBook find(SQLiteDatabase db, String titleKey, String authorKey) {
        try (Cursor cursor = db.query(TABLE, BOOK_COLUMNS, "title_key = ? AND author_key = ?",
                new String[]{titleKey, authorKey}, null, null, null)) {
            return cursor.moveToFirst() ? readBook(cursor) : null;
        }
    }

    public static boolean delete(Context context, long id) {
        return forContext(context).getWritableDatabase().delete(TABLE, ID_CLAUSE, idArgument(id)) == 1;
    }

    static SaveResult save(Context context, long id, String title, String author, String review,
                           String readDate, int ratingHalf) {
        title = trim(title);
        author = trim(author);
        if (title.isEmpty()) throw new IllegalArgumentException("A book title is required");
        if (ratingHalf < 0 || ratingHalf > 10) throw new IllegalArgumentException("Invalid rating");
        if (!readDate.isEmpty()) LocalDate.parse(readDate);

        String titleKey = normalized(title);
        String authorKey = normalized(author);
        ContentValues values = new ContentValues();
        values.put("title", title);
        values.put("author", author);
        values.put("review", review);
        values.put("read_date", readDate);
        values.put("rating_half", ratingHalf);
        values.put("title_key", titleKey);
        values.put("author_key", authorKey);

        SQLiteDatabase db = forContext(context).getWritableDatabase();
        db.beginTransaction();
        try {
            ReadingBook existing = find(db, titleKey, authorKey);
            if (existing != null && existing.id != id) return SaveResult.DUPLICATE;
            if (id == 0) db.insertOrThrow(TABLE, null, values);
            else if (db.update(TABLE, values, ID_CLAUSE, idArgument(id)) == 0) return SaveResult.DELETED;
            db.setTransactionSuccessful();
            return SaveResult.SAVED;
        } finally {
            db.endTransaction();
        }
    }

    static String trim(String value) {
        return value == null ? "" : EDGE_SPACES.matcher(value).replaceAll("");
    }

    private static String normalized(String value) {
        String folded = Normalizer.normalize(trim(value), Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replace('ё', 'е');
        String words = WORD_SEPARATORS.matcher(folded).replaceAll(" ").trim();
        // Keep a punctuation-only title distinct from other titles without letters, and from an empty author.
        return words.isEmpty() ? folded : words;
    }

    private static ReadingBook readBook(Cursor cursor) {
        return new ReadingBook(cursor.getLong(0), cursor.getString(1), cursor.getString(2),
                cursor.getString(3), cursor.getString(4), cursor.getInt(5));
    }

    private static String[] idArgument(long id) {
        return new String[]{Long.toString(id)};
    }
}
