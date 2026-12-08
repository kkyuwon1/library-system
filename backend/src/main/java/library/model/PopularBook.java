package library.model;

/** 최근 대출 횟수 순위 한 줄. 같은 서명의 여러 권은 하나로 묶었고 bookId 는 그중 하나. */
public record PopularBook(int rank, String bookId, String title, String author, int loanCount) {
}
