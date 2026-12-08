package library.model;

/** 조회한 도서 한 권. genreId 와 genreName 은 장르가 지정되지 않은 책이면 null. */
public record Book(String bookId, String isbn, String title, String author, String publisher,
                   String storageRoom, Integer genreId, String genreName, BookStatus status) {
}
