package library.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.stream.Collectors;
import library.TestDatabase;
import library.model.Book;
import library.model.BookStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BookDaoTest {
    private BookDao books;

    @BeforeEach
    void setUp() {
        books = new BookDao(TestDatabase.fresh());
    }

    private Set<String> ids(String keyword) {
        return books.search(keyword).stream().map(Book::bookId).collect(Collectors.toSet());
    }

    @Test
    void findsByPartOfTitle() {
        assertEquals(Set.of("T001", "T002"), ids("데이터"));
    }

    @Test
    void findsByExactBookId() {
        assertEquals(Set.of("T003"), ids("T003"));
        assertEquals(Set.of(), ids("T00"));
    }

    @Test
    void findsByAuthorOrPublisher() {
        assertEquals(Set.of("T003"), ids("박역사"));
        assertEquals(Set.of("T001", "T005"), ids("한빛"));
    }

    @Test
    void blankKeywordReturnsEveryBook() {
        assertEquals(6, books.search("").size());
        assertEquals(6, books.search("   ").size());
        assertEquals(6, books.search(null).size());
    }

    @Test
    void noMatchReturnsEmptyList() {
        assertTrue(books.search("없는책제목").isEmpty());
    }

    @Test
    void percentAndUnderscoreAreSearchedLiterally() {
        assertEquals(Set.of("T005"), ids("100%"));
        assertEquals(Set.of("T005"), ids("%"));
        assertEquals(Set.of(), ids("_"));
    }

    @Test
    void quotesInKeywordAreSafe() {
        assertEquals(Set.of("T006"), ids("It's"));
        assertEquals(Set.of(), ids("' OR '1'='1"));
    }

    @Test
    void reportsStatusOfEachBook() {
        assertEquals(BookStatus.AVAILABLE, books.findById("T001").orElseThrow().status());
        assertEquals(BookStatus.BORROWED, books.findById("T002").orElseThrow().status());
        assertEquals(BookStatus.UNBORROWABLE, books.findById("T003").orElseThrow().status());
        assertEquals(BookStatus.LOST, books.findById("T004").orElseThrow().status());
    }

    @Test
    void readsAllColumns() {
        Book b = books.findById("T001").orElseThrow();
        assertEquals("9790000000011", b.isbn());
        assertEquals("데이터베이스 개론", b.title());
        assertEquals("김데이터", b.author());
        assertEquals("한빛", b.publisher());
        assertEquals("제1자료실", b.storageRoom());
        assertEquals(2, b.genreId());
        assertEquals("과학", b.genreName());
    }

    @Test
    void bookWithoutGenreHasNullGenre() {
        Book b = books.findById("T005").orElseThrow();
        assertNull(b.genreId());
        assertNull(b.genreName());
    }

    @Test
    void findByIdOfUnknownBookIsEmpty() {
        assertTrue(books.findById("NOPE").isEmpty());
    }
}
