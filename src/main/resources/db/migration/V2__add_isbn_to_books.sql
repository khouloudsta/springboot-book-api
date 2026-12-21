-- Add an optional ISBN to each book.
ALTER TABLE books
    ADD COLUMN isbn VARCHAR(13);

-- Prevent duplicate ISBN values.
ALTER TABLE books
    ADD CONSTRAINT uk_books_isbn UNIQUE (isbn);