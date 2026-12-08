package library.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import library.TestDatabase;
import library.db.Database;
import library.model.BookStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LoanDaoTest {
    private LoanDao loans;
    private BookDao books;

    @BeforeEach
    void setUp() {
        Database db = TestDatabase.fresh();
        loans = new LoanDao(db);
        books = new BookDao(db);
    }

    @Test
    void returningABorrowedBookMakesItAvailable() {
        assertEquals(BookStatus.BORROWED, books.findById("T002").orElseThrow().status());

        assertTrue(loans.returnBook("T002"));

        assertEquals(BookStatus.AVAILABLE, books.findById("T002").orElseThrow().status());
    }

    @Test
    void returningABookThatIsNotOnLoanReportsFalse() {
        assertFalse(loans.returnBook("T001"));
    }

    @Test
    void returningTwiceReportsFalseTheSecondTime() {
        assertTrue(loans.returnBook("T002"));
        assertFalse(loans.returnBook("T002"));
    }

    @Test
    void returningAnUnknownBookReportsFalse() {
        assertFalse(loans.returnBook("NOPE"));
    }
}
