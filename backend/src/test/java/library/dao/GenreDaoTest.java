package library.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import library.TestDatabase;
import library.model.Book;
import library.model.Genre;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GenreDaoTest {
    private GenreDao genres;
    private BookDao books;

    @BeforeEach
    void setUp() {
        genres = new GenreDao(TestDatabase.fresh());
        books = new BookDao(TestDatabase.fresh());
    }

    @Test
    void listsGenresInIdOrder() {
        assertEquals(List.of(new Genre(1, "소설"), new Genre(2, "과학"), new Genre(3, "역사")), genres.list());
    }

    @Test
    void checksExistence() {
        assertTrue(genres.exists(2));
        assertFalse(genres.exists(999));
    }

    private Set<String> ids(String keyword, Integer genreId) {
        return books.search(keyword, genreId).stream().map(Book::bookId).collect(Collectors.toSet());
    }

    @Test
    void searchCanBeNarrowedByGenre() {
        assertEquals(Set.of("T001", "T002", "T006"), ids("", 2));
        assertEquals(Set.of("T001", "T002"), ids("데이터", 2));
        assertEquals(Set.of(), ids("데이터", 3));
        assertEquals(6, books.search(null, null).size());
    }
}
