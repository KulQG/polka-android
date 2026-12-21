package ru.polkann.app;

/** A work and its personal reading notes. Empty strings and zero represent unset fields. */
public final class ReadingBook {
    public final long id;
    public final String title;
    public final String author;
    public final String review;
    public final String readDate;
    public final int ratingHalf;

    ReadingBook(long id, String title, String author, String review, String readDate, int ratingHalf) {
        this.id = id;
        this.title = title;
        this.author = author;
        this.review = review;
        this.readDate = readDate;
        this.ratingHalf = ratingHalf;
    }
}
