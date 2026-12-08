package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import library.TestDatabase;
import library.db.Database;
import library.model.Member;
import library.model.MemberSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** fixture: M001 홍길동(T002 대출 중), M002 김영희. */
class MemberServiceTest {
    private Database db;
    private MemberService service;

    @BeforeEach
    void setUp() {
        db = TestDatabase.fresh();
        service = new MemberService(db);
    }

    @Test
    void registerTrimsAndStores() {
        Member m = service.register(new Member(" M003 ", " 박철수 ", " 010-1234-5678 "));
        assertEquals(new Member("M003", "박철수", "010-1234-5678"), m);
    }

    @Test
    void phoneIsOptional() {
        assertNull(service.register(new Member("M003", "박철수", "  ")).phoneNumber());
    }

    @Test
    void registerRejectsBadInput() {
        assertCode("INVALID_INPUT", () -> service.register(new Member("1234", "숫자", null)));
        assertCode("INVALID_INPUT", () -> service.register(new Member("M", "한글자", null)));
        assertCode("INVALID_INPUT", () -> service.register(new Member("M 3", "공백", null)));
        assertCode("INVALID_INPUT", () -> service.register(new Member("M003", " ", null)));
        assertCode("INVALID_INPUT", () -> service.register(new Member("M003", "가".repeat(51), null)));
        assertCode("INVALID_INPUT", () -> service.register(new Member("M003", "박철수", "공일공")));
    }

    @Test
    void duplicateIdIsRejectedIgnoringCase() {
        assertCode("DUPLICATE_MEMBER", () -> service.register(new Member("m001", "중복", null)));
    }

    @Test
    void updateChangesNameAndPhone() {
        Member m = service.update(new Member("m001", "홍길순", "010-9999-0000"));
        assertEquals(new Member("M001", "홍길순", "010-9999-0000"), m);
    }

    @Test
    void updateUnknownMemberIsNotFound() {
        assertCode("MEMBER_NOT_FOUND", () -> service.update(new Member("NOPE", "누구", null)));
    }

    @Test
    void listShowsLoanCounts() {
        List<MemberSummary> all = service.list(null, null);
        assertEquals(List.of("M001", "M002"), all.stream().map(MemberSummary::memberId).toList());
        assertEquals(1, all.get(0).borrowedCount());
        assertEquals(0, all.get(1).borrowedCount());
    }

    @Test
    void listSearchesByIdNameOrPhone() {
        assertEquals("M002", service.list("김영", "").get(0).memberId());
        assertEquals("M001", service.list("0000-0001", "all").get(0).memberId());
        assertEquals("M002", service.list("m002", null).get(0).memberId());
        assertEquals(0, service.list("100%", null).size());
    }

    @Test
    void filtersBorrowingOverdueAndPenalty() throws SQLException {
        assertEquals(List.of("M001"), ids(service.list(null, "borrowing")));
        assertEquals(List.of(), ids(service.list(null, "overdue")));

        exec("UPDATE borrowedbooks SET DueDate = CURDATE() - INTERVAL 2 DAY WHERE BookID = 'T002'");
        exec("INSERT INTO latemembers VALUES ('M002', CURDATE() + INTERVAL 4 DAY)");

        List<MemberSummary> overdue = service.list(null, "overdue");
        assertEquals(List.of("M001"), ids(overdue));
        assertEquals(1, overdue.get(0).overdueCount());
        List<MemberSummary> penalty = service.list(null, "PENALTY");
        assertEquals(List.of("M002"), ids(penalty));
    }

    @Test
    void unknownFilterIsInvalid() {
        assertCode("INVALID_INPUT", () -> service.list(null, "vip"));
    }

    private static List<String> ids(List<MemberSummary> list) {
        return list.stream().map(MemberSummary::memberId).toList();
    }

    private static void assertCode(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
    }

    private void exec(String sql) throws SQLException {
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }
}
