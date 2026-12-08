package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import library.TestDatabase;
import library.dao.BookDao;
import library.db.Database;
import library.model.BookStatus;
import library.model.BorrowCheck;
import library.model.Loan;
import library.model.MemberDetail;
import library.model.ReturnResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** fixture: T002 는 M001 이 대출 중(7일 남음). T003 대출 불가, T004 분실. T001·T005·T006 대출 가능. */
class LoanServiceTest {
    private Database db;
    private LoanService service;

    @BeforeEach
    void setUp() {
        db = TestDatabase.fresh();
        service = new LoanService(db);
    }

    // ---- 대출 ----

    @Test
    void borrowRecordsLoanForFourteenDays() {
        Loan loan = service.borrow("M002", "T001");

        assertEquals("T001", loan.bookId());
        assertEquals("M002", loan.memberId());
        assertEquals("김영희", loan.memberName());
        assertEquals(14, loan.daysLeft());
        assertEquals(0, loan.renewCount());
        assertEquals(BookStatus.BORROWED, new BookDao(db).findById("T001").orElseThrow().status());
    }

    @Test
    void borrowAcceptsIdsWithSurroundingSpaces() {
        assertEquals("T001", service.borrow(" M002 ", " T001 ").bookId());
    }

    @Test
    void thirdBookIsOverTheLimit() {
        service.borrow("M001", "T001");   // M001: T002 + T001 = 2권
        assertCode("BORROW_LIMIT", () -> service.borrow("M001", "T005"));
    }

    @Test
    void memberWithOverdueBookCannotBorrow() throws SQLException {
        exec("UPDATE borrowedbooks SET DueDate = CURDATE() - INTERVAL 1 DAY WHERE BookID = 'T002'");
        assertCode("BORROW_OVERDUE", () -> service.borrow("M001", "T001"));
    }

    @Test
    void suspendedMemberCannotBorrowAndSeesWhenItEnds() throws SQLException {
        exec("INSERT INTO latemembers VALUES ('M002', CURDATE() + INTERVAL 3 DAY)");
        ServiceException e = assertCode("BORROW_PENALTY", () -> service.borrow("M002", "T001"));
        assertTrue(e.getMessage().contains("부터 대출 가능"), e.getMessage());
    }

    @Test
    void expiredSuspensionNoLongerBlocks() throws SQLException {
        exec("INSERT INTO latemembers VALUES ('M002', CURDATE())");
        assertEquals("T001", service.borrow("M002", "T001").bookId());
        assertEquals(0, count("SELECT COUNT(*) FROM latemembers WHERE MemberID = 'M002'"));
    }

    @Test
    void booksThatAreNotAvailableCannotBeBorrowed() {
        assertCode("BOOK_NOT_AVAILABLE", () -> service.borrow("M002", "T002"));
        assertCode("BOOK_NOT_AVAILABLE", () -> service.borrow("M002", "T003"));
        assertCode("BOOK_NOT_AVAILABLE", () -> service.borrow("M002", "T004"));
    }

    @Test
    void unknownMemberOrBookIsNotFound() {
        assertCode("MEMBER_NOT_FOUND", () -> service.borrow("NOPE", "T001"));
        assertCode("BOOK_NOT_FOUND", () -> service.borrow("M002", "NOPE"));
    }

    @Test
    void blankIdsAreInvalid() {
        assertCode("INVALID_INPUT", () -> service.borrow(" ", "T001"));
        assertCode("INVALID_INPUT", () -> service.borrow("M002", null));
    }

    // ---- 반납 ----

    @Test
    void onTimeReturnWritesHistoryWithoutPenalty() {
        ReturnResult r = service.returnBook("T002");

        assertEquals("M001", r.memberId());
        assertEquals(0, r.overdueDays());
        assertNull(r.penaltyUntil());
        assertEquals(BookStatus.AVAILABLE, new BookDao(db).findById("T002").orElseThrow().status());
        MemberDetail d = service.detail("M001");
        assertEquals(1, d.history().size());
        assertEquals("T002", d.history().get(0).bookId());
        assertEquals(BorrowCheck.OK, d.borrowCheck());
    }

    @Test
    void lateReturnSuspendsForTheDaysLate() throws SQLException {
        exec("UPDATE borrowedbooks SET DueDate = CURDATE() - INTERVAL 3 DAY WHERE BookID = 'T002'");
        service.overdue();   // 미반납 목록에 올라간다
        assertEquals(1, count("SELECT COUNT(*) FROM unreturnedbooks WHERE BookID = 'T002'"));

        ReturnResult r = service.returnBook("T002");

        assertEquals(3, r.overdueDays());
        assertEquals(today().plusDays(3), r.penaltyUntil());
        assertEquals(0, count("SELECT COUNT(*) FROM unreturnedbooks"));
        MemberDetail d = service.detail("M001");
        assertEquals(BorrowCheck.PENALTY, d.borrowCheck());
        assertEquals(3, d.history().get(0).overdueDays());
    }

    @Test
    void longerExistingSuspensionIsKept() throws SQLException {
        exec("INSERT INTO latemembers VALUES ('M001', CURDATE() + INTERVAL 10 DAY)");
        exec("UPDATE borrowedbooks SET DueDate = CURDATE() - INTERVAL 2 DAY WHERE BookID = 'T002'");

        assertEquals(today().plusDays(10), service.returnBook("T002").penaltyUntil());
    }

    @Test
    void returningABookThatIsNotOnLoanFails() {
        assertCode("NOT_BORROWED", () -> service.returnBook("T001"));
        assertCode("BOOK_NOT_FOUND", () -> service.returnBook("NOPE"));
    }

    // ---- 연장 ----

    @Test
    void renewAddsSevenDaysUpToTwice() {
        assertEquals(14, service.renew("T002").daysLeft());
        Loan second = service.renew("T002");
        assertEquals(21, second.daysLeft());
        assertEquals(2, second.renewCount());
        assertCode("RENEW_LIMIT", () -> service.renew("T002"));
    }

    @Test
    void overdueBookCannotBeRenewed() throws SQLException {
        exec("UPDATE borrowedbooks SET DueDate = CURDATE() - INTERVAL 1 DAY WHERE BookID = 'T002'");
        assertCode("RENEW_OVERDUE", () -> service.renew("T002"));
    }

    @Test
    void suspendedMemberCannotRenew() throws SQLException {
        exec("INSERT INTO latemembers VALUES ('M001', CURDATE() + INTERVAL 2 DAY)");
        assertCode("RENEW_PENALTY", () -> service.renew("T002"));
    }

    @Test
    void memberCanRenewOnlyOwnBook() {
        assertEquals(1, service.renew("T002", "M001").renewCount());
        assertCode("NOT_YOUR_LOAN", () -> service.renew("T002", "M002"));
        assertCode("NOT_BORROWED", () -> service.renew("T001", "M002"));
    }

    // ---- 현황 ----

    @Test
    void overdueListsOnlyLateLoans() throws SQLException {
        service.borrow("M002", "T001");
        exec("UPDATE borrowedbooks SET DueDate = CURDATE() - INTERVAL 5 DAY WHERE BookID = 'T001'");

        var overdue = service.overdue();

        assertEquals(1, overdue.size());
        assertEquals("T001", overdue.get(0).bookId());
        assertEquals(-5, overdue.get(0).daysLeft());
        assertTrue(overdue.get(0).overdue());
    }

    @Test
    void detailShowsCurrentLoansAndLimit() {
        service.borrow("M001", "T001");
        MemberDetail d = service.detail("m001");

        assertEquals("M001", d.member().memberId());
        assertEquals(2, d.loans().size());
        assertEquals(BorrowCheck.LIMIT, d.borrowCheck());
        assertNull(d.penaltyUntil());
    }

    // ---- 도우미 ----

    private static ServiceException assertCode(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
        return e;
    }

    private void exec(String sql) throws SQLException {
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    private int count(String sql) throws SQLException {
        try (Connection c = db.open(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private LocalDate today() throws SQLException {
        try (Connection c = db.open(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT CURDATE()")) {
            rs.next();
            return rs.getDate(1).toLocalDate();
        }
    }
}
