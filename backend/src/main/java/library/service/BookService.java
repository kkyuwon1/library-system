package library.service;

import java.util.List;
import java.util.Locale;
import library.dao.BookDao;
import library.dao.GenreDao;
import library.dao.LoanDao;
import library.dao.MemberDao;
import library.dao.RecommendationDao;
import library.db.Database;
import library.model.Book;
import library.model.BookDetail;
import library.model.BookForm;
import library.model.BookStatus;
import library.model.Genre;
import library.model.NewBook;
import library.service.ServiceException.Kind;

/** 도서 검색·등록·수정·상태 변경. 등록·수정할 때 입력값을 검사하고 다듬는다. */
public final class BookService {
    private static final int MAX_TEXT = 255;

    private final BookDao books;
    private final GenreDao genres;
    private final MemberDao members;
    private final LoanDao loans;
    private final RecommendationDao recommendations;

    public BookService(Database db) {
        this.books = new BookDao(db);
        this.genres = new GenreDao(db);
        this.members = new MemberDao(db);
        this.loans = new LoanDao(db);
        this.recommendations = new RecommendationDao(db);
    }

    public List<Book> search(String keyword, Integer genreId) {
        return books.search(keyword, genreId);
    }

    public List<Genre> genres() {
        return genres.list();
    }

    /** 입력을 검사·정리한 뒤 등록하고, 저장된 도서를 돌려준다. */
    public Book register(NewBook input) {
        return register(BookForm.of(input));
    }

    /**
     * 등록. 분류명이 있으면 함께 저장하고, 기증자 회원ID 가 있으면 기증으로 기록한다.
     * 같은 서명의 대기 중 희망 도서는 등록 트리거가 구비 처리한다.
     */
    public Book register(BookForm input) {
        String bookId = trimToNull(input.bookId());
        if (bookId == null) {
            throw ServiceException.invalid("도서ID를 입력해 주세요.");
        }
        if (!bookId.matches("[A-Za-z0-9-]{1,20}")) {
            throw ServiceException.invalid("도서ID는 영문, 숫자, 하이픈(-)으로 20자 이내여야 합니다.");
        }
        NewBook clean = clean(bookId, input);
        String classification = text(input.classification(), "분류");
        String donorId = trimToNull(input.donorId());
        if (donorId != null) {
            donorId = members.findById(donorId).orElseThrow(() -> new ServiceException(Kind.NOT_FOUND,
                    "MEMBER_NOT_FOUND", "없는 회원ID입니다 (기증자): " + input.donorId().strip())).memberId();
        }
        if (books.findById(bookId).isPresent()) {
            throw new ServiceException(Kind.RULE_VIOLATION, "DUPLICATE_BOOK", "이미 등록된 도서ID입니다: " + bookId);
        }
        books.insert(clean);
        if (classification != null) {
            books.setClassification(bookId, classification);
        }
        if (donorId != null) {
            books.insertDonation(bookId, donorId);
        }
        return books.findById(bookId).orElseThrow();
    }

    /** 도서 정보 수정. 도서ID 는 바꾸지 않는다. 분류명이 비면 분류를 지운다. */
    public Book update(BookForm input) {
        Book current = find(input.bookId());
        NewBook clean = clean(current.bookId(), input);
        String classification = text(input.classification(), "분류");
        books.update(clean);
        books.setClassification(current.bookId(), classification);
        return books.findById(current.bookId()).orElseThrow();
    }

    /**
     * 대출 가능·대출 불가·분실로 바꾼다. 대출 중인 도서는 반납 처리 뒤에만 바꿀 수 있다.
     *
     * @param status AVAILABLE, UNBORROWABLE, LOST
     * @param reason 대출 불가 사유 (대출 불가일 때 필수)
     */
    public Book changeStatus(String rawBookId, String status, String reason) {
        Book book = find(rawBookId);
        BookStatus target;
        try {
            target = BookStatus.valueOf(status == null ? "" : status.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ServiceException.invalid("알 수 없는 상태입니다: " + status);
        }
        if (target == BookStatus.BORROWED) {
            throw ServiceException.invalid("대출 중 상태는 대출·반납 데스크에서 처리");
        }
        if (book.status() == BookStatus.BORROWED) {
            throw new ServiceException(Kind.RULE_VIOLATION, "BOOK_ON_LOAN", "대출 중인 도서입니다. 반납 처리 후 변경하세요.");
        }
        String why = text(reason, "사유");
        if (target == BookStatus.UNBORROWABLE && why == null) {
            throw ServiceException.invalid("대출 불가 사유를 입력해 주세요.");
        }
        books.changeStatus(book.bookId(), target, why);
        return books.findById(book.bookId()).orElseThrow();
    }

    /** 직원 화면의 도서 상세. */
    public BookDetail detail(String rawBookId) {
        Book book = find(rawBookId);
        String id = book.bookId();
        String title = book.title() == null ? "" : book.title();
        return new BookDetail(book, books.classification(id), books.unborrowableReason(id), books.lostDate(id),
                books.donation(id).orElse(null), recommendations.find(id).orElse(null),
                loans.findByBook(id).orElse(null), books.countSameBook(title, book.author()), books.availableSameBook(title, book.author()),
                books.loanCount(id));
    }

    private Book find(String rawBookId) {
        String id = trimToNull(rawBookId);
        if (id == null) {
            throw ServiceException.invalid("도서ID를 입력해 주세요.");
        }
        return books.findById(id).orElseThrow(() ->
                new ServiceException(Kind.NOT_FOUND, "BOOK_NOT_FOUND", "없는 도서ID입니다: " + id));
    }

    /** 등록·수정 공통 검사. */
    private NewBook clean(String bookId, BookForm input) {
        String title = text(input.title(), "제목");
        if (title == null) {
            throw ServiceException.invalid("제목을 입력해 주세요.");
        }
        String isbn = trimToNull(input.isbn());
        if (isbn != null) {
            isbn = isbn.replaceAll("[\\s-]", "");
            if (!isbn.matches("\\d{13}")) {
                throw ServiceException.invalid("ISBN은 숫자 13자리여야 합니다. (하이픈은 빼도 됩니다)");
            }
        }
        Integer genreId = input.genreId();
        if (genreId != null && !genres.exists(genreId)) {
            throw ServiceException.invalid("없는 장르입니다: " + genreId);
        }
        return new NewBook(bookId, isbn, title, text(input.author(), "저자"),
                text(input.publisher(), "출판사"), text(input.storageRoom(), "자료실"), genreId);
    }

    private static String text(String value, String label) {
        String v = trimToNull(value);
        if (v != null && v.length() > MAX_TEXT) {
            throw ServiceException.invalid(label + "은(는) " + MAX_TEXT + "자 이하로 입력해 주세요.");
        }
        return v;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String v = value.strip();
        return v.isEmpty() ? null : v;
    }
}
