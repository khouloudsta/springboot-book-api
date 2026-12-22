package de.khouloudsta.bookapi;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpHeaders;

/**
 * Tests book persistence, retrieval, title filtering, pagination, and sorting
 * through real HTTP requests.
 * Uses an isolated PostgreSQL container instead of the development database.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private BookService bookService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * Verifies that a book created through the API is persisted in PostgreSQL
     * and can be retrieved using its generated identifier.
     */
    @Test
    void createAndGetBook_persistsBookInPostgres() {
        Map<String, String> request = Map.of(
                "title", "Integration Test Book"
        );

        ResponseEntity<Map> createResponse =
                restTemplate.postForEntity(
                        "/api/books",
                        request,
                        Map.class
                );

        assertEquals(HttpStatus.OK, createResponse.getStatusCode());

        Map<?, ?> createdBook = createResponse.getBody();
        assertNotNull(createdBook);
        assertEquals("Integration Test Book", createdBook.get("title"));
        assertNull(createdBook.get("authorName"));

        Number generatedId = (Number) createdBook.get("id");
        assertNotNull(generatedId);
        Long bookId = generatedId.longValue();

        Book persistedBook = bookRepository.findById(bookId)
                .orElseThrow();

        assertEquals("Integration Test Book", persistedBook.getTitle());
        assertNull(persistedBook.getAuthor());

        ResponseEntity<Map> getResponse =
                restTemplate.getForEntity(
                        "/api/books/" + bookId,
                        Map.class
                );

        assertEquals(HttpStatus.OK, getResponse.getStatusCode());

        Map<?, ?> retrievedBook = getResponse.getBody();
        assertNotNull(retrievedBook);
        assertEquals(
                bookId.longValue(),
                ((Number) retrievedBook.get("id")).longValue()
        );
        assertEquals("Integration Test Book", retrievedBook.get("title"));
        assertNull(retrievedBook.get("authorName"));
    }

    /**
     * Verifies case-insensitive title filtering and sorted pagination.
     * Unique search text prevents interference from other test data.
     * Expected ordering follows the PostgreSQL database collation.
     */
    @Test
    void search_filtersTitlesAndReturnsSortedPages() {
        String marker = UUID.randomUUID().toString();

        bookRepository.save(new Book(marker + " CLEAN B", null));
        bookRepository.save(new Book(marker + " clean A", null));
        bookRepository.save(new Book(marker + " Other", null));

        String url =
                "/api/books?title={title}&page={page}&size=1&sort=title,asc";

        ResponseEntity<Map> firstResponse =
                restTemplate.getForEntity(
                        url,
                        Map.class,
                        marker + " clean",
                        0
                );

        assertEquals(HttpStatus.OK, firstResponse.getStatusCode());

        Map<?, ?> firstPage = firstResponse.getBody();
        assertNotNull(firstPage);
        assertEquals(
                2,
                ((Number) firstPage.get("totalElements")).intValue()
        );
        assertEquals(
                2,
                ((Number) firstPage.get("totalPages")).intValue()
        );
        assertEquals(0, ((Number) firstPage.get("number")).intValue());
        assertEquals(1, ((Number) firstPage.get("size")).intValue());

        List<?> firstContent = (List<?>) firstPage.get("content");
        assertNotNull(firstContent);
        assertEquals(1, firstContent.size());

        ResponseEntity<Map> secondResponse =
                restTemplate.getForEntity(
                        url,
                        Map.class,
                        marker + " clean",
                        1
                );

        assertEquals(HttpStatus.OK, secondResponse.getStatusCode());

        Map<?, ?> secondPage = secondResponse.getBody();
        assertNotNull(secondPage);
        assertEquals(1, ((Number) secondPage.get("number")).intValue());

        List<?> secondContent = (List<?>) secondPage.get("content");
        assertNotNull(secondContent);
        assertEquals(1, secondContent.size());

        List<String> expectedTitles = bookRepository
                .findAll(Sort.by(Sort.Direction.ASC, "title"))
                .stream()
                .map(Book::getTitle)
                .filter(title -> title.startsWith(marker))
                .filter(title -> title.toLowerCase(Locale.ROOT)
                        .contains("clean"))
                .toList();

        assertEquals(2, expectedTitles.size());
        assertEquals(
                expectedTitles.get(0),
                ((Map<?, ?>) firstContent.get(0)).get("title")
        );
        assertEquals(
                expectedTitles.get(1),
                ((Map<?, ?>) secondContent.get(0)).get("title")
        );
    }

    /**
     * Verifies that book deletion participates in an existing transaction
     * and is rolled back when that transaction fails.
     */
    @Test
    void delete_isRolledBack_whenTransactionFails() {
        // Save the book before starting the transaction under test.
        Book book = bookRepository.save(
                new Book("Rollback Test " + UUID.randomUUID(), null)
        );
        Long bookId = book.getId();

        TransactionTemplate transaction =
                new TransactionTemplate(transactionManager);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> transaction.executeWithoutResult(status -> {
                    bookService.delete(bookId);

                    // Send the deletion to PostgreSQL before triggering failure.
                    bookRepository.flush();

                    assertFalse(bookRepository.existsById(bookId));

                    throw new IllegalStateException("Simulated failure");
                })
        );

        assertEquals("Simulated failure", exception.getMessage());

        // After rollback, the deleted book must exist again.
        assertTrue(bookRepository.existsById(bookId));
    }

    /**
     * Verifies ISBN persistence and rejects duplicate ISBN values.
     */
    @Test
    void create_persistsIsbnAndRejectsDuplicate() {
        String isbn = "9780132350884";
        Long createdBookId = null;

        try {
            ResponseEntity<Map> firstResponse = restTemplate.postForEntity(
                    "/api/books",
                    Map.of(
                            "title", "Clean Code",
                            "isbn", isbn
                    ),
                    Map.class
            );

            assertEquals(HttpStatus.OK, firstResponse.getStatusCode());

            Map<?, ?> firstBody = firstResponse.getBody();
            assertNotNull(firstBody);
            assertNotNull(firstBody.get("id"));

            createdBookId = ((Number) firstBody.get("id")).longValue();

            assertEquals(isbn, firstBody.get("isbn"));

            Book persistedBook = bookRepository.findById(createdBookId)
                    .orElseThrow();

            assertEquals(isbn, persistedBook.getIsbn());

            ResponseEntity<Map> duplicateResponse =
                    restTemplate.postForEntity(
                            "/api/books",
                            Map.of(
                                    "title", "Duplicate ISBN Book",
                                    "isbn", isbn
                            ),
                            Map.class
                    );

            assertEquals(
                    HttpStatus.CONFLICT,
                    duplicateResponse.getStatusCode()
            );

            Map<?, ?> errorBody = duplicateResponse.getBody();
            assertNotNull(errorBody);
            assertEquals("ISBN already exists", errorBody.get("error"));
            assertEquals(409, ((Number) errorBody.get("status")).intValue());

            // The rejected request must not replace the original book.
            Book originalBook = bookRepository.findById(createdBookId)
                    .orElseThrow();

            assertEquals("Clean Code", originalBook.getTitle());
            assertEquals(isbn, originalBook.getIsbn());
        } finally {
            // Release the ISBN so other tests can reuse it.
            if (createdBookId != null) {
                bookRepository.deleteById(createdBookId);
            }
        }
    }

    /**
     * Verifies that updating a book replaces its ISBN in PostgreSQL.
     */
    @Test
    void update_replacesIsbn() {
        Book book = new Book("ISBN Update Test", null);
        book.setIsbn("9780132350884");

        Long bookId = bookRepository.save(book).getId();

        try {
            String newIsbn = "9780134685991";

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(
                    org.springframework.http.MediaType.APPLICATION_JSON
            );

            HttpEntity<Map<String, String>> request = new HttpEntity<>(
                    Map.of(
                            "title", "Updated Book",
                            "isbn", newIsbn
                    ),
                    headers
            );

            ResponseEntity<Map> response = restTemplate.exchange(
                    "/api/books/" + bookId,
                    HttpMethod.PUT,
                    request,
                    Map.class
            );

            assertEquals(HttpStatus.OK, response.getStatusCode());

            Map<?, ?> body = response.getBody();
            assertNotNull(body);
            assertEquals(newIsbn, body.get("isbn"));
            assertEquals("Updated Book", body.get("title"));

            Book updatedBook = bookRepository.findById(bookId)
                    .orElseThrow();

            assertEquals(newIsbn, updatedBook.getIsbn());
            assertEquals("Updated Book", updatedBook.getTitle());
        } finally {
            bookRepository.deleteById(bookId);
        }
    }

    /**
     * Verifies that omitting ISBN on update clears the stored value.
     */
    @Test
    void update_withoutIsbn_clearsExistingIsbn() {
        Book book = new Book("ISBN Removal Test", null);
        book.setIsbn("9780132350884");

        Long bookId = bookRepository.save(book).getId();

        try {
            HttpEntity<Map<String, String>> request = new HttpEntity<>(
                    Map.of("title", "Book Without ISBN")
            );

            ResponseEntity<Map> response = restTemplate.exchange(
                    "/api/books/" + bookId,
                    HttpMethod.PUT,
                    request,
                    Map.class
            );

            assertEquals(HttpStatus.OK, response.getStatusCode());

            Map<?, ?> body = response.getBody();
            assertNotNull(body);
            assertTrue(body.containsKey("isbn"));
            assertNull(body.get("isbn"));

            Book updatedBook = bookRepository.findById(bookId)
                    .orElseThrow();

            assertNull(updatedBook.getIsbn());
            assertEquals("Book Without ISBN", updatedBook.getTitle());
        } finally {
            bookRepository.deleteById(bookId);
        }
    }

    /**
     * Verifies that a duplicate ISBN update is rejected
     * without changing either stored book.
     */
    @Test
    void update_withDuplicateIsbn_preservesExistingData() {
        Book first = new Book("First Book", null);
        first.setIsbn("9780132350884");

        Book second = new Book("Second Book", null);
        second.setIsbn("9780134685991");

        Long firstId = bookRepository.save(first).getId();

        try {
            Long secondId = bookRepository.save(second).getId();

            try {
                HttpEntity<Map<String, String>> request = new HttpEntity<>(
                        Map.of(
                                "title", "Changed Title",
                                "isbn", first.getIsbn()
                        )
                );

                ResponseEntity<Map> response = restTemplate.exchange(
                        "/api/books/" + secondId,
                        HttpMethod.PUT,
                        request,
                        Map.class
                );

                assertEquals(HttpStatus.CONFLICT, response.getStatusCode());

                Map<?, ?> body = response.getBody();
                assertNotNull(body);
                assertEquals("ISBN already exists", body.get("error"));
                assertEquals(409, ((Number) body.get("status")).intValue());

                Book unchangedSecond = bookRepository.findById(secondId)
                        .orElseThrow();

                assertEquals("Second Book", unchangedSecond.getTitle());
                assertEquals("9780134685991", unchangedSecond.getIsbn());

                Book unchangedFirst = bookRepository.findById(firstId)
                        .orElseThrow();

                assertEquals("First Book", unchangedFirst.getTitle());
                assertEquals("9780132350884", unchangedFirst.getIsbn());
            } finally {
                bookRepository.deleteById(secondId);
            }
        } finally {
            bookRepository.deleteById(firstId);
        }
    }
}