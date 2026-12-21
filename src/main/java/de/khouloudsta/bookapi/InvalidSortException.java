package de.khouloudsta.bookapi;

/**
 * Indicates that a requested sort field is not supported by the API.
 */
public class InvalidSortException extends RuntimeException {

    public InvalidSortException() {
        super("Invalid sort field. Allowed fields: id, title");
    }
}