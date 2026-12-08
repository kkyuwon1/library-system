package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import library.TestDatabase;
import library.db.Database;
import library.model.BookStatus;
import library.model.PopularBook;
import library.model.Recommendation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** fixture: 직원 9001, 9002. T002 대출 중(7일 전 대출), T004 분실. */
class RecommendationServiceTest {
    private Database db;
    private RecommendationService service;

    @BeforeEach
    void setUp() {
        db = TestDatabase.fresh();
        service = new RecommendationService(db);
    }

    @Test
    void recommendAddsAndUpdates() {
        Recommendation r = service.recommend(9001, " t002 ", " 입문서로 추천 ");
        assertEquals("T002", r.bookId());
        assertEquals("데이터 과학 입문", r.title());
        assertEquals("직원일", r.employeeName());
        assertEquals("입문서로 추천", r.comment());
        assertEquals(BookStatus.BORROWED, r.status());

        Recommendation again = service.recommend(9002, "T002", null);
        assertEquals("직원이", again.employeeName());
        assertEquals(null, again.comment());
        assertEquals(1, service.list().size());
    }

    @Test
    void removeAndErrors() {
        service.recommend(9001, "T001", "좋은 책");
        service.remove("T001");
        assertEquals(List.of(), service.list());

        assertCode("NOT_RECOMMENDED", () -> service.remove("T001"));
        assertCode("BOOK_NOT_FOUND", () -> service.recommend(9001, "NOPE", null));
        assertCode("BOOK_LOST", () -> service.recommend(9001, "T004", null));
        assertCode("INVALID_INPUT", () -> service.recommend(9001, "T001", "가".repeat(101)));
    }

    @Test
    void popularCountsLastThreeMonthsGroupedByTitle() throws SQLException {
        exec("""
                INSERT INTO books (BookID, Title, Author) VALUES ('T007', '데이터 과학 입문', '이분석')
                """);
        exec("""
                INSERT INTO loanhistory (BookID, MemberID, BorrowDate, DueDate, ReturnDate) VALUES
                  ('T001', 'M001', CURDATE() - INTERVAL 10 DAY, CURDATE(), CURDATE()),
                  ('T001', 'M002', CURDATE() - INTERVAL 40 DAY, CURDATE(), CURDATE()),
                  ('T007', 'M002', CURDATE() - INTERVAL 20 DAY, CURDATE(), CURDATE()),
                  ('T006', 'M001', CURDATE() - INTERVAL 200 DAY, CURDATE(), CURDATE())
                """);

        List<PopularBook> top = service.popular();

        // 데이터 과학 입문: T002 대출 중 1 + T007 이력 1 = 2, 데이터베이스 개론 2. 동률은 서명 순.
        assertEquals(List.of("데이터 과학 입문", "데이터베이스 개론"), top.stream().map(PopularBook::title).toList());
        assertEquals(List.of(2, 2), top.stream().map(PopularBook::loanCount).toList());
        assertEquals(1, top.get(0).rank());
    }

    private void exec(String sql) throws SQLException {
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    private static void assertCode(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
    }
}
