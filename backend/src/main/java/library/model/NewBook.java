package library.model;

/** 새로 등록할 도서의 입력값. genreId 는 없으면 null. */
public record NewBook(String bookId, String isbn, String title, String author, String publisher,
                      String storageRoom, Integer genreId) {
}
