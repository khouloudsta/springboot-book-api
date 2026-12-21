package de.khouloudsta.bookapi;

/**
 * Response DTO exposing a book identifier, title, author name, and ISBN.
 * The author name and ISBN may be null.
 */
public class BookResponse {

    private final Long id;
    private final String title;
    private final String authorName;
    private final String isbn;

    public BookResponse(
            Long id,
            String title,
            String authorName,
            String isbn
    ) {
        this.id = id;
        this.title = title;
        this.authorName = authorName;
        this.isbn = isbn;
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getAuthorName() {
        return authorName;
    }

    public String getIsbn() {
        return isbn;
    }
}