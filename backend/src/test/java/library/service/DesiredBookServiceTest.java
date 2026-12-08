package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import library.TestDatabase;
import library.db.Database;
import library.model.BookForm;
import library.model.DesiredBook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class DesiredBookServiceTest {
    private DesiredBookService service;
    private BookService books;

    @BeforeEach
    void setUp() {
        Database db = TestDatabase.fresh();
        service = new DesiredBookService(db);
        books = new BookService(db);
    }

    @Test
    void memberRequestsABook() {
        DesiredBook r = service.request("M001", " 불편한 편의점 ", "김호연", " ");

        assertEquals("REQUESTED", r.status());
        assertEquals("불편한 편의점", r.title());
        assertNull(r.publisher());
        assertEquals("홍길동", r.memberName());
        assertNotNull(r.requestDate());
        assertEquals(List.of(r), service.mine("M001"));
    }

    @Test
    void titleIsRequired() {
        assertCode("INVALID_INPUT", () -> service.request("M001", "  ", null, null));
    }

    @Test
    void ownedTitleCannotBeRequestedIgnoringSpaces() {
        ServiceException e = assertCode("ALREADY_OWNED", () -> service.request("M001", "데이터과학 입문", null, null));
        assertTrue(e.getMessage().contains("대출 가능 0권"), e.getMessage());
    }

    @Test
    void sameTitleTwiceIsRejected() {
        service.request("M001", "불편한 편의점", null, null);
        assertCode("DUPLICATE_REQUEST", () -> service.request("M001", "불편한편의점", null, null));
        assertEquals("REQUESTED", service.request("M002", "불편한 편의점", null, null).status());
    }

    @Test
    void atMostThreePendingRequests() {
        service.request("M001", "책 하나", null, null);
        service.request("M001", "책 둘", null, null);
        service.request("M001", "책 셋", null, null);
        assertCode("REQUEST_LIMIT", () -> service.request("M001", "책 넷", null, null));
    }

    @Test
    void registeringTheBookMarksRequestsAcquired() {
        DesiredBook mine = service.request("M001", "불편한 편의점", null, null);
        DesiredBook other = service.request("M002", "불편한편의점", null, null);
        DesiredBook unrelated = service.request("M002", "다른 책", null, null);

        books.register(new BookForm("T400", null, "불편한 편의점", "김호연", null, null, null, null, null));

        for (DesiredBook r : List.of(mine, other)) {
            DesiredBook now = service.list("acquired").stream()
                    .filter(x -> x.requestId() == r.requestId()).findFirst().orElseThrow();
            assertEquals("T400", now.bookId());
            assertNotNull(now.processedDate());
        }
        assertEquals("REQUESTED", service.list("REQUESTED").stream()
                .filter(x -> x.requestId() == unrelated.requestId()).findFirst().orElseThrow().status());
        // 구비되면 대기 건수에서 빠진다
        service.request("M001", "책 하나", null, null);
        service.request("M001", "책 둘", null, null);
        service.request("M001", "책 셋", null, null);
    }

    @Test
    void authorDecidesWhetherASameTitledBookIsOwned() {
        // 소장 도서: 데이터베이스 개론 / 김데이터
        assertCode("ALREADY_OWNED", () -> service.request("M001", "데이터베이스 개론", "김 데이터", null));
        assertCode("ALREADY_OWNED", () -> service.request("M001", "데이터베이스 개론", null, null));
        DesiredBook other = service.request("M001", "데이터베이스 개론", "다른저자", null);
        assertEquals("REQUESTED", other.status());
    }

    @Test
    void sameTitleWithDifferentAuthorIsNotADuplicate() {
        service.request("M001", "코스모스", "칼 세이건", null);
        assertCode("DUPLICATE_REQUEST", () -> service.request("M001", "코스모스", "칼세이건", null));
        assertCode("DUPLICATE_REQUEST", () -> service.request("M001", "코스모스", null, null));
        service.request("M001", "코스모스", "앤 드루얀", null);
    }

    @Test
    void registeringASameTitledBookByAnotherAuthorDoesNotAcquire() {
        DesiredBook sagan = service.request("M001", "코스모스", "칼 세이건", null);
        DesiredBook any = service.request("M002", "코스모스", null, null);

        books.register(new BookForm("T401", null, "코스모스", "다른 저자", null, null, null, null, null));
        assertEquals("REQUESTED", status(sagan));
        assertEquals("ACQUIRED", status(any));

        books.register(new BookForm("T402", null, "코스모스", "칼세이건", null, null, null, null, null));
        assertEquals("ACQUIRED", status(sagan));
    }

    private String status(DesiredBook r) {
        return service.list(null).stream().filter(x -> x.requestId() == r.requestId()).findFirst().orElseThrow()
                .status();
    }

    @Test
    void staffRejectsWithReason() {
        DesiredBook r = service.request("M001", "불편한 편의점", null, null);

        DesiredBook rejected = service.reject(r.requestId(), " 예산 부족 ");

        assertEquals("REJECTED", rejected.status());
        assertEquals("예산 부족", rejected.rejectReason());
        assertCode("ALREADY_PROCESSED", () -> service.reject(r.requestId(), "다시"));
        assertCode("INVALID_INPUT", () -> service.reject(r.requestId(), " "));
        assertCode("REQUEST_NOT_FOUND", () -> service.reject(9999, "사유"));
        assertCode("INVALID_INPUT", () -> service.reject(null, "사유"));
    }

    @Test
    void listFiltersByStatus() {
        DesiredBook a = service.request("M001", "책 하나", null, null);
        service.request("M002", "책 둘", null, null);
        service.reject(a.requestId(), "사유");

        assertEquals(2, service.list(null).size());
        assertEquals(1, service.list("requested").size());
        assertEquals(1, service.list("REJECTED").size());
        assertCode("INVALID_INPUT", () -> service.list("done"));
    }

    private static ServiceException assertCode(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
        return e;
    }
}
