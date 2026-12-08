package library.model;

/** CheckCanBorrow 함수의 결과. */
public enum BorrowCheck {
    OK("대출 가능"),
    PENALTY("대출 정지"),
    OVERDUE("연체 도서 있음"),
    LIMIT("대출 한도 도달");

    private final String label;

    BorrowCheck(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
