package de.khouloudsta.bookapi;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;

/**
 * Tests author operations independently of the database.
 */
@ExtendWith(MockitoExtension.class)
class AuthorServiceTest {

    @Mock
    private AuthorRepository repository;

    @InjectMocks
    private AuthorService service;

    @Test
    void getAll_returnsStoredAuthors() {
        // Arrange: prepare the repository response.
        Author author = new Author();
        author.setName("Robert C. Martin");

        when(repository.findAll()).thenReturn(List.of(author));

        // Act: call the service.
        List<Author> result = service.getAll();

        // Assert: check the returned data and repository call.
        assertEquals(1, result.size());
        assertEquals("Robert C. Martin", result.get(0).getName());
        verify(repository).findAll();
    }

    @Test
    void getAll_returnsEmptyListWhenNoAuthorsExist() {
        // Arrange: the repository contains no authors.
        when(repository.findAll()).thenReturn(List.of());

        // Act: retrieve all authors.
        List<Author> result = service.getAll();

        // Assert: an empty result is returned.
        assertEquals(0, result.size());
        verify(repository).findAll();
    }

    @Test
    void create_savesAuthorWithRequestedName() {
        // Arrange: prepare the request and repository response.
        AuthorRequest request = new AuthorRequest();
        request.setName("Robert C. Martin");

        Author savedAuthor = new Author();
        savedAuthor.setName("Robert C. Martin");

        when(repository.save(any(Author.class))).thenReturn(savedAuthor);

        // Act: create the author.
        Author result = service.create(request);

        // Assert: inspect the author passed to the repository.
        ArgumentCaptor<Author> captor =
                ArgumentCaptor.forClass(Author.class);

        verify(repository).save(captor.capture());

        assertEquals("Robert C. Martin", captor.getValue().getName());
        assertSame(savedAuthor, result);
    }
}