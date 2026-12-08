package library.service;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import library.dao.BookDao;
import library.dao.DesiredBookDao;
import library.db.Database;
import library.model.DesiredBook;
import library.service.ServiceException.Kind;

/**
 * 희망 도서 신청과 처리.
 * 구비는 직원이 도서를 등록하면 MySQL 트리거(trg_books_after_insert)가 같은 도서(SameBook: 도서명, 양쪽에 저자가 있으면 저자까지)의 신청을 구비 완료로 바꾼다.
 */
public final class DesiredBookService {
    /** 회원 한 명이 동시에 대기시킬 수 있는 신청 수. */
    public static final int MAX_PENDING = 3;
    private static final int MAX_TEXT = 255;
    private static final Set<String> STATUSES = Set.of("REQUESTED", "ACQUIRED", "REJECTED");

    private final DesiredBookDao requests;
    private final BookDao books;

    public DesiredBookService(Database db) {
        this.requests = new DesiredBookDao(db);
        this.books = new BookDao(db);
    }

    /** 회원의 신청. memberId 는 로그인한 회원 (이미 확인됨). */
    public DesiredBook request(String memberId, String rawTitle, String rawAuthor, String rawPublisher) {
        String title = text(rawTitle, "도서명");
        if (title == null) {
            throw ServiceException.invalid("도서명을 입력해 주세요.");
        }
        String author = text(rawAuthor, "저자");
        String publisher = text(rawPublisher, "출판사");
        // 저자를 적었으면 저자까지 같아야 같은 도서다 (도서명이 같은 다른 책 구분).
        int owned = books.countSameBook(title, author);
        if (owned > 0) {
            int available = books.availableSameBook(title, author);
            throw rule("ALREADY_OWNED", "이미 소장 중인 도서입니다. (" + owned + "권 중 대출 가능 " + available + "권)");
        }
        if (requests.pendingSameBook(memberId, title, author)) {
            throw rule("DUPLICATE_REQUEST", "같은 도서로 대기 중인 신청이 있습니다.");
        }
        if (requests.pendingCount(memberId) >= MAX_PENDING) {
            throw rule("REQUEST_LIMIT", "대기 중 신청 한도 초과입니다. (1인 " + MAX_PENDING + "건)");
        }
        int id = requests.insert(memberId, title, author, publisher);
        return requests.find(id).orElseThrow();
    }

    public List<DesiredBook> mine(String memberId) {
        return requests.byMember(memberId);
    }

    /** @param status REQUESTED, ACQUIRED, REJECTED 또는 빈 값(전체) */
    public List<DesiredBook> list(String status) {
        if (status == null || status.isBlank()) {
            return requests.list(null);
        }
        String s = status.strip().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(s)) {
            throw ServiceException.invalid("알 수 없는 상태입니다: " + status);
        }
        return requests.list(s);
    }

    /** 대기 중인 신청을 반려한다. 사유 필수. */
    public DesiredBook reject(Integer requestId, String rawReason) {
        if (requestId == null) {
            throw ServiceException.invalid("신청 번호가 없습니다.");
        }
        String reason = text(rawReason, "반려 사유");
        if (reason == null) {
            throw ServiceException.invalid("반려 사유를 입력해 주세요.");
        }
        DesiredBook current = requests.find(requestId).orElseThrow(() ->
                new ServiceException(Kind.NOT_FOUND, "REQUEST_NOT_FOUND", "없는 신청입니다: " + requestId));
        if (!requests.reject(current.requestId(), reason)) {
            throw rule("ALREADY_PROCESSED", "이미 처리된 신청입니다.");
        }
        return requests.find(current.requestId()).orElseThrow();
    }

    private static String text(String value, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        if (v.length() > MAX_TEXT) {
            throw ServiceException.invalid(label + "은(는) " + MAX_TEXT + "자 이하로 입력해 주세요.");
        }
        return v;
    }

    private static ServiceException rule(String code, String message) {
        return new ServiceException(Kind.RULE_VIOLATION, code, message);
    }
}
