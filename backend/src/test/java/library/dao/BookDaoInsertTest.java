package library.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import library.TestDatabase;
import library.db.DataAccessException;
import library.model.Book;
import library.model.BookStatus;
import library.model.NewBook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BookDaoInsertTest {
    private BookDao books;

    @BeforeEach
    void setUp() {
        books = new BookDao(TestDatabase.fresh());
    }

    @Test
    void insertedBookCanBeReadBack() {
        books.insert(new NewBook("T100", "9790000000103", "새로 들어온 책", "새 저자", "새 출판사", "제1자료실", 1));

        Book b = books.findById("T100").orElseThrow();
        assertEquals("9790000000103", b.isbn());
        assertEquals("새로 들어온 책", b.title());
        assertEquals("새 저자", b.author());
        assertEquals("새 출판사", b.publisher());
        assertEquals("제1자료실", b.storageRoom());
        assertEquals("소설", b.genreName());
        assertEquals(BookStatus.AVAILABLE, b.status());
    }

    @Test
    void genreIsOptional() {
        books.insert(new NewBook("T101", "9790000000110", "장르 없는 책", "저자", "출판사", "제1자료실", null));
        assertNull(books.findById("T101").orElseThrow().genreId());
    }

    @Test
    void titleWithQuoteIsStoredAsIs() {
        books.insert(new NewBook("T102", "9790000000127", "It's a '; DROP TABLE books; --", "저자", "출판사", "제1자료실", 1));
        assertEquals("It's a '; DROP TABLE books; --", books.findById("T102").orElseThrow().title());
        assertEquals(7, books.search("").size());
    }

    @Test
    void duplicateBookIdFails() {
        NewBook duplicate = new NewBook("T001", "9790000000134", "중복", "저자", "출판사", "제1자료실", 1);
        assertThrows(DataAccessException.class, () -> books.insert(duplicate));
        assertEquals("데이터베이스 개론", books.findById("T001").orElseThrow().title());
    }

    @Test
    void unknownGenreFails() {
        NewBook unknownGenre = new NewBook("T103", "9790000000141", "책", "저자", "출판사", "제1자료실", 999);
        assertThrows(DataAccessException.class, () -> books.insert(unknownGenre));
    }
}
