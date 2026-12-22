package de.khouloudsta.bookapi;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;


/**
 * Tests author HTTP endpoints and request validation.
 */
@WebMvcTest(AuthorController.class)
@Import(ApiExceptionHandler.class)
class AuthorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthorService service;

    @Test
    void create_withBlankName_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/authors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Validation failed"))
                .andExpect(jsonPath("$.fields.name")
                        .value("Name cannot be empty"));

        verifyNoInteractions(service);
    }

    @Test
    void create_withValidName_returnsAuthor() throws Exception {
        // Arrange: prepare the service response.
        Author author = new Author();
        author.setName("Robert C. Martin");

        when(service.create(any(AuthorRequest.class))).thenReturn(author);

        // Act and assert: send JSON and check the response.
        mockMvc.perform(post("/api/authors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"name": "Robert C. Martin"}
                            """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Robert C. Martin"));

        // Check that the request name reached the service.
        ArgumentCaptor<AuthorRequest> captor =
                ArgumentCaptor.forClass(AuthorRequest.class);

        verify(service).create(captor.capture());
        assertEquals("Robert C. Martin", captor.getValue().getName());
    }

    @Test
    void getAll_returnsAuthors() throws Exception {
        // Arrange: prepare two stored authors.
        Author first = new Author();
        first.setName("Robert C. Martin");

        Author second = new Author();
        second.setName("Joshua Bloch");

        when(service.getAll()).thenReturn(List.of(first, second));

        // Act and assert: check the returned JSON list.
        mockMvc.perform(get("/api/authors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name")
                        .value("Robert C. Martin"))
                .andExpect(jsonPath("$[1].name")
                        .value("Joshua Bloch"));

        verify(service).getAll();
    }

    @Test
    void getAll_whenNoAuthorsExist_returnsEmptyList() throws Exception {
        when(service.getAll()).thenReturn(List.of());

        mockMvc.perform(get("/api/authors"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        verify(service).getAll();
    }
}