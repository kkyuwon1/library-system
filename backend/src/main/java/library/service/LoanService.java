package library.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import library.dao.BookDao;
import library.dao.LoanDao;
import library.dao.MemberDao;
import library.db.Database;
import library.model.Book;
import library.model.BorrowCheck;
import library.model.Loan;
import library.model.LoanPolicy;
import library.model.Member;
import library.model.MemberDetail;
import library.model.PastLoan;
import library.model.ReturnResult;
import library.service.ServiceException.Kind;

/**
 * 대출·반납·연장과 회원별 대출 현황.
 * 규칙 판정은 MySQL 의 CheckCanBorrow·ExtendLoan, 반납 뒤처리는 반납 트리거가 하고,
 * 여기서는 입력 확인과 결과를 화면용 메시지로 바꾸는 일을 한다.
 */
public final class LoanService {
    private static final int HISTORY_LIMIT = 20;
    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("M월 d일");

    private final LoanPolicy policy;
    private final LoanDao loans;
    private final BookDao books;
    private final MemberDao members;

    public LoanService(Database db) {
        this(db, LoanPolicy.STANDARD);
    }

    public LoanService(Database db, LoanPolicy policy) {
        this.policy = policy;
        this.loans = new LoanDao(db);
        this.books = new BookDao(db);
        this.members = new MemberDao(db);
    }

    public LoanPolicy policy() {
        return policy;
    }

    /** 대출. 성공하면 새 대출을 돌려준다. */
    public Loan borrow(String rawMemberId, String rawBookId) {
        Member member = member(rawMemberId);
        Book book = book(rawBookId);
        switch (book.status()) {
            case BORROWED -> throw notAvailable("이미 대출 중인 도서입니다.");
            case UNBORROWABLE -> throw notAvailable("대출 불가 도서입니다. (관내 열람만)");
            case LOST -> throw notAvailable("분실 처리된 도서입니다.");
            case AVAILABLE -> { }
        }
        loans.refreshOverdue();
        BorrowCheck check;
        try {
            check = loans.borrow(member.memberId(), book.bookId(), policy.maxBooks(), policy.loanDays());
        } catch (LoanDao.BookAlreadyBorrowedException e) {
            throw notAvailable("이미 대출 중인 도서입니다.");
        }
        switch (check) {
            case PENALTY -> throw rule("BORROW_PENALTY", "대출 정지 중입니다. "
                    + penaltyText(loans.penaltyUntil(member.memberId()).orElse(null)));
            case OVERDUE -> throw rule("BORROW_OVERDUE", "연체 도서가 있어 대출할 수 없습니다. 연체 도서를 먼저 반납하세요.");
            case LIMIT -> throw rule("BORROW_LIMIT", "대출 한도 초과입니다. (1인 " + policy.maxBooks() + "권)");
            case OK -> { }
        }
        return loans.findByBook(book.bookId()).orElseThrow();
    }

    /** 반납. 늦었으면 반납 트리거가 늦은 날수만큼 대출 정지를 건다. */
    public ReturnResult returnBook(String rawBookId) {
        Book book = book(rawBookId);
        Loan loan = loans.findByBook(book.bookId()).orElseThrow(this::notBorrowed);
        if (!loans.returnBook(book.bookId())) {
            throw notBorrowed();
        }
        PastLoan done = loans.lastReturn(book.bookId()).orElseThrow();
        LocalDate penalty = done.overdueDays() > 0 && loan.memberId() != null
                ? loans.penaltyUntil(loan.memberId()).orElse(null)
                : null;
        return new ReturnResult(book.bookId(), book.title(), loan.memberId(), loan.memberName(),
                done.overdueDays(), penalty);
    }

    /** 직원이 하는 연장. */
    public Loan renew(String rawBookId) {
        return renew(rawBookId, null);
    }

    /**
     * 연장. ownerId 가 있으면 그 회원이 빌린 책만 연장한다 (이용자가 직접 연장할 때).
     */
    public Loan renew(String rawBookId, String ownerId) {
        String bookId = required(rawBookId, "도서ID");
        Loan loan = loans.findByBook(bookId).orElseThrow(this::notBorrowed);
        if (ownerId != null && !ownerId.equalsIgnoreCase(loan.memberId())) {
            throw new ServiceException(Kind.FORBIDDEN, "NOT_YOUR_LOAN", "본인이 대출한 도서만 연장할 수 있습니다.");
        }
        loans.refreshOverdue();
        String result = loans.extend(loan.bookId(), policy.renewDays(), policy.maxRenewals());
        switch (result) {
            case "OK" -> { }
            case "NOT_BORROWED" -> throw notBorrowed();
            case "OVERDUE" -> throw rule("RENEW_OVERDUE", "연체 도서는 연장할 수 없습니다. 반납해 주세요.");
            case "PENALTY" -> throw rule("RENEW_PENALTY", "대출 정지 중에는 연장할 수 없습니다. "
                    + penaltyText(loans.penaltyUntil(loan.memberId()).orElse(null)));
            case "LIMIT" -> throw rule("RENEW_LIMIT", "연장 횟수 초과입니다. (최대 " + policy.maxRenewals() + "회)");
            default -> throw new IllegalStateException("ExtendLoan 결과를 알 수 없습니다: " + result);
        }
        return loans.findByBook(loan.bookId()).orElseThrow();
    }

    /** 반납 예정일이 지난 대출 전체. */
    public List<Loan> overdue() {
        loans.refreshOverdue();
        return loans.overdue();
    }

    /** 회원 한 명의 대출 현황. */
    public MemberDetail detail(String rawMemberId) {
        Member member = member(rawMemberId);
        loans.refreshOverdue();
        String id = member.memberId();
        return new MemberDetail(member, loans.checkCanBorrow(id, policy.maxBooks()),
                loans.penaltyUntil(id).orElse(null), loans.byMember(id), loans.history(id, HISTORY_LIMIT));
    }

    private Member member(String rawMemberId) {
        String id = required(rawMemberId, "회원ID");
        return members.findById(id).orElseThrow(() ->
                new ServiceException(Kind.NOT_FOUND, "MEMBER_NOT_FOUND", "없는 회원ID입니다: " + id));
    }

    private Book book(String rawBookId) {
        String id = required(rawBookId, "도서ID");
        return books.findById(id).orElseThrow(() ->
                new ServiceException(Kind.NOT_FOUND, "BOOK_NOT_FOUND", "없는 도서ID입니다: " + id));
    }

    private static String required(String value, String label) {
        if (value == null || value.isBlank()) {
            throw ServiceException.invalid(label + "를 입력해 주세요.");
        }
        return value.strip();
    }

    private static String penaltyText(LocalDate until) {
        return until == null ? "" : "(" + until.format(MONTH_DAY) + "부터 대출 가능)";
    }

    private ServiceException notBorrowed() {
        return rule("NOT_BORROWED", "대출 중인 도서가 아닙니다.");
    }

    private static ServiceException notAvailable(String message) {
        return rule("BOOK_NOT_AVAILABLE", message);
    }

    private static ServiceException rule(String code, String message) {
        return new ServiceException(Kind.RULE_VIOLATION, code, message);
    }
}
