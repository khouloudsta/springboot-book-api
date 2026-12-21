package de.khouloudsta.bookapi;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.ISBN;

/**
 * Input DTO for creating or updating a book.
 * The title must not be blank.
 * Optional ISBN values must be valid ISBN-13 values without separators.
 * A non-null authorId must reference an existing author.
 * Omitting authorId or isbn on update clears the corresponding value.
 */
public class BookRequest {

    @NotBlank(message = "Title cannot be empty")
    private String title;

    private Long authorId;

    @Pattern(
            regexp = "[0-9]{13}",
            message = "ISBN must contain exactly 13 digits without separators"
    )
    @ISBN(
            type = ISBN.Type.ISBN_13,
            message = "ISBN must be a valid ISBN-13"
    )
    private String isbn;

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Long getAuthorId() {
        return authorId;
    }

    public void setAuthorId(Long authorId) {
        this.authorId = authorId;
    }

    public String getIsbn() {
        return isbn;
    }

    public void setIsbn(String isbn) {
        this.isbn = isbn;
    }
}