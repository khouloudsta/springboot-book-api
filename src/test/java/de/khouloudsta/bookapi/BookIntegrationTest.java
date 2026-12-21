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
}