package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import library.TestDatabase;
import library.model.Book;
import library.model.BookDetail;
import library.model.BookForm;
import library.model.BookStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** 도서 수정·상태 변경·기증·상세. fixture: T002 대출 중, T003 대출 불가(훼손), T004 분실. */
class BookManagementTest {
    private BookService service;

    @BeforeEach
    void setUp() {
        service = new BookService(TestDatabase.fresh());
    }

    private static BookForm form(String id, String title, String classification, String donorId) {
        return new BookForm(id, null, title, "저자", "출판사", "제1자료실", 1, classification, donorId);
    }

    @Test
    void registerStoresClassificationAndDonation() {
        service.register(form("T300", "기증받은 책", " 813 한국소설 ", " m002 "));

        BookDetail d = service.detail("T300");
        assertEquals("813 한국소설", d.classification());
        assertNotNull(d.donation());
        assertEquals("M002", d.donation().donorId());
        assertEquals("김영희", d.donation().donorName());
        assertNotNull(d.donation().donationDate());
    }

    @Test
    void registerWithUnknownDonorChangesNothing() {
        assertCode("MEMBER_NOT_FOUND", () -> service.register(form("T301", "책", null, "NOPE")));
        assertCode("BOOK_NOT_FOUND", () -> service.detail("T301"));
    }

    @Test
    void updateChangesFieldsAndClassification() {
        Book b = service.update(new BookForm("t001", "979-0-00-000001-1", " 데이터베이스 개론 2판 ", "김데이터",
                "한빛", "제3자료실", 2, "005 데이터베이스", "무시됨"));

        assertEquals("T001", b.bookId());
        assertEquals("데이터베이스 개론 2판", b.title());
        assertEquals("제3자료실", b.storageRoom());
        assertEquals("005 데이터베이스", service.detail("T001").classification());
        assertNull(service.detail("T001").donation());

        service.update(form("T001", "데이터베이스 개론 2판", " ", null));
        assertNull(service.detail("T001").classification());
    }

    @Test
    void updateValidatesLikeRegister() {
        assertCode("INVALID_INPUT", () -> service.update(form("T001", " ", null, null)));
        assertCode("BOOK_NOT_FOUND", () -> service.update(form("NOPE", "책", null, null)));
    }

    @Test
    void statusChangesBetweenAvailableUnborrowableAndLost() {
        Book b = service.changeStatus("T001", "unborrowable", "참고도서");
        assertEquals(BookStatus.UNBORROWABLE, b.status());
        assertEquals("참고도서", service.detail("T001").statusReason());

        b = service.changeStatus("T001", "LOST", null);
        assertEquals(BookStatus.LOST, b.status());
        BookDetail d = service.detail("T001");
        assertNull(d.statusReason());
        assertNotNull(d.lostDate());

        assertEquals(BookStatus.AVAILABLE, service.changeStatus("T004", "AVAILABLE", null).status());
        assertEquals(BookStatus.AVAILABLE, service.changeStatus("T003", "AVAILABLE", null).status());
    }

    @Test
    void statusChangeRules() {
        assertCode("BOOK_ON_LOAN", () -> service.changeStatus("T002", "LOST", null));
        assertCode("INVALID_INPUT", () -> service.changeStatus("T001", "UNBORROWABLE", " "));
        assertCode("INVALID_INPUT", () -> service.changeStatus("T001", "BORROWED", null));
        assertCode("INVALID_INPUT", () -> service.changeStatus("T001", "broken", null));
        assertCode("BOOK_NOT_FOUND", () -> service.changeStatus("NOPE", "LOST", null));
    }

    @Test
    void detailShowsLoanStockAndCounts() {
        BookDetail borrowed = service.detail("T002");
        assertEquals("M001", borrowed.loan().memberId());
        assertEquals(1, borrowed.loanCount());
        assertEquals(1, borrowed.sameTitleTotal());
        assertEquals(0, borrowed.sameTitleAvailable());

        // 띄어쓰기만 다른 같은 도서(같은 저자)는 재고에 함께 센다
        service.register(new BookForm("T302", null, "데이터 과학입문", "이 분석", null, null, null, null, null));
        // 도서명이 같아도 저자가 다르면 다른 도서
        service.register(new BookForm("T303", null, "데이터 과학 입문", "딴사람", null, null, null, null, null));
        BookDetail copy = service.detail("T302");
        assertEquals(2, copy.sameTitleTotal());
        assertEquals(1, copy.sameTitleAvailable());
        assertNull(copy.loan());
        assertEquals(1, service.detail("T303").sameTitleTotal());
    }

    private static void assertCode(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
    }
}
