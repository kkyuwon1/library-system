package library.model;

/** 도서의 현재 상태. 여러 조건에 해당하면 아래쪽(분실)이 우선한다. */
public enum BookStatus {
    AVAILABLE("대출 가능"),
    BORROWED("대출 중"),
    UNBORROWABLE("대출 불가"),
    LOST("분실");

    private final String label;

    BookStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
