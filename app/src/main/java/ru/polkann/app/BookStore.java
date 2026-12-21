package ru.polkann.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** The app-private, device-local reading diary. */
public final class BookStore extends SQLiteOpenHelper {
    private static final String TABLE = "reading_books";
    private static final String WISHLIST = "wishlist";
    private static final String[] BOOK_COLUMNS = {"id", "title", "author", "review", "read_date", "rating_half"};
    private static final String[] WISH_COLUMNS = {"id", "title", "author"};
    private static final String ID_CLAUSE = "id = ?";
    private static final Pattern WORD_SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}\\p{M}]+");
    private static final Pattern EDGE_SPACES = Pattern.compile("^[\\p{Z}\\s]+|[\\p{Z}\\s]+$");
    private static final Pattern PATRONYMIC = Pattern.compile("[а-я]{2,}(?:вич|вна|ична|ич)");
    private static BookStore instance;

    enum SaveResult { SAVED, DUPLICATE, DELETED }

    private BookStore(Context context) {
        super(context, "reading-diary.db", null, 2);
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
        createWishlist(db);
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion != 1 || newVersion != 2) {
            throw new IllegalStateException("Unsupported diary database version " + oldVersion);
        }
        createWishlist(db);
    }

    private static void createWishlist(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + WISHLIST + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, author TEXT NOT NULL, "
                + "title_key TEXT NOT NULL, author_key TEXT NOT NULL, UNIQUE (title_key, author_key))");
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

    static ReadingBook findRead(Context context, String title, String author) {
        return matchAuthor(forContext(context).getReadableDatabase(), false,
                normalized(title), normalized(author)).unique();
    }

    static List<ReadingBook> wishes(Context context) {
        List<ReadingBook> wishes = new ArrayList<>();
        SQLiteDatabase db = forContext(context).getReadableDatabase();
        try (Cursor cursor = db.query(WISHLIST, WISH_COLUMNS, null, null, null, null, "id DESC")) {
            while (cursor.moveToNext()) wishes.add(readWish(cursor));
        }
        return wishes;
    }

    static ReadingBook findWish(Context context, String title, String author) {
        return matchAuthor(forContext(context).getReadableDatabase(), true,
                normalized(title), normalized(author)).unique();
    }

    static boolean addWish(Context context, String title, String author) {
        title = trim(title);
        author = trim(author);
        if (title.isEmpty()) return false;
        String titleKey = normalized(title);
        String authorKey = normalized(author);
        ContentValues values = new ContentValues();
        values.put("title", title);
        values.put("author", author);
        values.put("title_key", titleKey);
        values.put("author_key", authorIdentity(authorKey));
        SQLiteDatabase db = forContext(context).getWritableDatabase();
        db.beginTransaction();
        try {
            if (matchAuthor(db, false, titleKey, authorKey).book != null
                    || matchAuthor(db, true, titleKey, authorKey).book != null) return false;
            long id = db.insertWithOnConflict(WISHLIST, null, values, SQLiteDatabase.CONFLICT_IGNORE);
            db.setTransactionSuccessful();
            return id != -1;
        } finally {
            db.endTransaction();
        }
    }

    static boolean deleteWish(Context context, long id) {
        return forContext(context).getWritableDatabase().delete(WISHLIST, ID_CLAUSE, idArgument(id)) == 1;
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
        return save(context, id, 0, title, author, review, readDate, ratingHalf);
    }

    static SaveResult save(Context context, long id, long wishId, String title, String author,
                           String review, String readDate, int ratingHalf) {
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
            AuthorMatch existing = matchAuthor(db, false, titleKey, authorKey);
            if (existing.book != null && (existing.ambiguous || existing.book.id != id)) {
                return SaveResult.DUPLICATE;
            }
            if (id == 0) db.insertOrThrow(TABLE, null, values);
            else if (db.update(TABLE, values, ID_CLAUSE, idArgument(id)) == 0) return SaveResult.DELETED;
            ReadingBook matchingWish = matchAuthor(db, true, titleKey, authorKey).unique();
            if (wishId != 0) db.delete(WISHLIST, ID_CLAUSE, idArgument(wishId));
            if (matchingWish != null && matchingWish.id != wishId) {
                db.delete(WISHLIST, ID_CLAUSE, idArgument(matchingWish.id));
            }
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

    private static String authorIdentity(String normalizedAuthor) {
        String[] parts = normalizedAuthor.split(" ");
        Arrays.sort(parts);
        return String.join(" ", parts);
    }

    private static AuthorMatch matchAuthor(SQLiteDatabase db, boolean wish, String titleKey, String authorKey) {
        String identity = authorIdentity(authorKey);
        AuthorMatch match = new AuthorMatch();
        try (Cursor cursor = db.query(wish ? WISHLIST : TABLE, wish ? WISH_COLUMNS : BOOK_COLUMNS,
                "title_key = ?", new String[]{titleKey}, null, null, "id ASC")) {
            while (cursor.moveToNext()) {
                String otherAuthor = normalized(cursor.getString(2));
                String otherIdentity = authorIdentity(otherAuthor);
                int rank = authorRank(authorKey, identity, otherAuthor, otherIdentity);
                if (rank == 0 || rank < match.rank) continue;
                if (rank == match.rank) {
                    match.ambiguous = true;
                } else {
                    match.book = wish ? readWish(cursor) : readBook(cursor);
                    match.rank = rank;
                    match.ambiguous = false;
                }
            }
        }
        return match;
    }

    private static int authorRank(String author, String identity, String other, String otherIdentity) {
        if (author.equals(other)) return 3;
        if (identity.equals(otherIdentity)) return 2;
        if (omitsPatronymic(identity, otherIdentity) || omitsPatronymic(otherIdentity, identity)) return 1;
        return 0;
    }

    private static boolean omitsPatronymic(String shortName, String fullName) {
        String[] shorter = shortName.split(" ");
        String[] fuller = fullName.split(" ");
        if (shorter.length != 2 || fuller.length != 3) return false;
        int omitted = -1;
        for (int i = 0; i < fuller.length; i++) {
            if (!PATRONYMIC.matcher(fuller[i]).matches()) continue;
            if (omitted != -1) return false;
            omitted = i;
        }
        return omitted != -1 && shorter[0].equals(fuller[omitted == 0 ? 1 : 0])
                && shorter[1].equals(fuller[omitted == 2 ? 1 : 2]);
    }

    private static final class AuthorMatch {
        ReadingBook book;
        int rank;
        boolean ambiguous;

        ReadingBook unique() { return ambiguous ? null : book; }
    }

    private static ReadingBook readWish(Cursor cursor) {
        return new ReadingBook(cursor.getLong(0), cursor.getString(1), cursor.getString(2), "", "", 0);
    }

    private static String[] idArgument(long id) {
        return new String[]{Long.toString(id)};
    }
}
