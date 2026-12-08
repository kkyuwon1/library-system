package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import library.TestDatabase;
import library.model.Book;
import library.model.BookStatus;
import library.model.NewBook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BookServiceTest {
    private BookService service;

    @BeforeEach
    void setUp() {
        service = new BookService(TestDatabase.fresh());
    }

    private static NewBook book(String id, String isbn, String title, Integer genreId) {
        return new NewBook(id, isbn, title, "저자", "출판사", "제1자료실", genreId);
    }

    private void assertRejected(NewBook input, String code, String messagePart) {
        ServiceException e = assertThrows(ServiceException.class, () -> service.register(input));
        assertEquals(code, e.code());
        assertTrue(e.getMessage().contains(messagePart), e.getMessage());
    }

    @Test
    void registersAndReturnsTheStoredBook() {
        Book b = service.register(book("T200", "9790000000200", "새 책", 1));
        assertEquals("T200", b.bookId());
        assertEquals("소설", b.genreName());
        assertEquals(BookStatus.AVAILABLE, b.status());
    }

    @Test
    void trimsValuesAndStoresBlankOptionalFieldsAsNull() {
        Book b = service.register(new NewBook("  T201 ", " 979-0-00-000020-1 ", "  공백 책  ", " ", "", null, null));
        assertEquals("T201", b.bookId());
        assertEquals("9790000000201", b.isbn());
        assertEquals("공백 책", b.title());
        assertNull(b.author());
        assertNull(b.publisher());
        assertNull(b.storageRoom());
        assertNull(b.genreId());
    }

    @Test
    void isbnIsOptional() {
        assertNull(service.register(book("T202", "", "ISBN 없는 책", null)).isbn());
    }

    @Test
    void rejectsMissingOrMalformedBookId() {
        assertRejected(book(" ", "", "제목", null), "INVALID_INPUT", "도서ID");
        assertRejected(book("T 203", "", "제목", null), "INVALID_INPUT", "도서ID");
        assertRejected(book("T".repeat(21), "", "제목", null), "INVALID_INPUT", "도서ID");
    }

    @Test
    void rejectsMissingTitle() {
        assertRejected(book("T204", "", "  ", null), "INVALID_INPUT", "제목");
    }

    @Test
    void rejectsIsbnThatIsNotThirteenDigits() {
        assertRejected(book("T205", "979000000020", "제목", null), "INVALID_INPUT", "ISBN");
        assertRejected(book("T205", "97900000002AB", "제목", null), "INVALID_INPUT", "ISBN");
    }

    @Test
    void rejectsUnknownGenre() {
        assertRejected(book("T206", "", "제목", 999), "INVALID_INPUT", "장르");
    }

    @Test
    void rejectsDuplicateBookId() {
        assertRejected(book("T001", "", "제목", null), "DUPLICATE_BOOK", "T001");
    }

    @Test
    void rejectsTooLongText() {
        assertRejected(book("T207", "", "가".repeat(256), null), "INVALID_INPUT", "제목");
    }

    @Test
    void searchPassesGenreThrough() {
        assertEquals(3, service.search("", 2).size());
    }
}
