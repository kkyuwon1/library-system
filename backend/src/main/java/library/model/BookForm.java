package library.model;

/**
 * 직원 화면의 도서 등록·수정 입력값. NewBook 에 분류명과 기증자를 더했다.
 * 수정할 때 donorId 는 쓰지 않는다 (기증은 등록할 때만 기록).
 */
public record BookForm(String bookId, String isbn, String title, String author, String publisher,
                       String storageRoom, Integer genreId, String classification, String donorId) {

    public static BookForm of(NewBook b) {
        return new BookForm(b.bookId(), b.isbn(), b.title(), b.author(), b.publisher(), b.storageRoom(),
                b.genreId(), null, null);
    }
}
