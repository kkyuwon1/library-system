package library.service;

import java.util.List;
import library.dao.BookDao;
import library.dao.RecommendationDao;
import library.db.Database;
import library.model.Book;
import library.model.PopularBook;
import library.model.Recommendation;
import library.service.ServiceException.Kind;

/** 사서 추천 도서와 최근 인기 도서. */
public final class RecommendationService {
    /** 인기 도서를 셀 기간(개월)과 보여 줄 개수. 리포트: 최근 3달간 최다 대출 도서. */
    public static final int POPULAR_MONTHS = 3;
    public static final int POPULAR_LIMIT = 5;
    private static final int MAX_COMMENT = 100;

    private final RecommendationDao recommendations;
    private final BookDao books;

    public RecommendationService(Database db) {
        this.recommendations = new RecommendationDao(db);
        this.books = new BookDao(db);
    }

    public List<Recommendation> list() {
        return recommendations.list();
    }

    public List<PopularBook> popular() {
        return recommendations.popular(POPULAR_MONTHS, POPULAR_LIMIT);
    }

    /** 추천한다. 이미 추천된 책이면 한 줄 평과 추천자를 바꾼다. 분실 도서는 추천할 수 없다. */
    public Recommendation recommend(int employeeId, String rawBookId, String rawComment) {
        Book book = find(rawBookId);
        if (book.status() == library.model.BookStatus.LOST) {
            throw new ServiceException(Kind.RULE_VIOLATION, "BOOK_LOST", "분실 도서는 추천할 수 없습니다.");
        }
        String comment = rawComment == null || rawComment.isBlank() ? null : rawComment.strip();
        if (comment != null && comment.length() > MAX_COMMENT) {
            throw ServiceException.invalid("한 줄 평은 " + MAX_COMMENT + "자 이하");
        }
        recommendations.upsert(book.bookId(), employeeId, comment);
        return recommendations.find(book.bookId()).orElseThrow();
    }

    public void remove(String rawBookId) {
        Book book = find(rawBookId);
        if (!recommendations.delete(book.bookId())) {
            throw new ServiceException(Kind.NOT_FOUND, "NOT_RECOMMENDED", "추천 도서가 아닙니다: " + book.bookId());
        }
    }

    private Book find(String rawBookId) {
        if (rawBookId == null || rawBookId.isBlank()) {
            throw ServiceException.invalid("도서ID를 입력해 주세요.");
        }
        String id = rawBookId.strip();
        return books.findById(id).orElseThrow(() ->
                new ServiceException(Kind.NOT_FOUND, "BOOK_NOT_FOUND", "없는 도서ID입니다: " + id));
    }
}
