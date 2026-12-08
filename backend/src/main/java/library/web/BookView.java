package library.web;

import library.model.Book;

/** 화면에 보내는 도서 JSON 의 모양. 상태는 코드와 한국어 표시를 함께 보낸다. */
record BookView(String bookId, String isbn, String title, String author, String publisher, String storageRoom,
                Integer genreId, String genreName, String status, String statusLabel) {

    static BookView of(Book b) {
        return new BookView(b.bookId(), b.isbn(), b.title(), b.author(), b.publisher(), b.storageRoom(),
                b.genreId(), b.genreName(), b.status().name(), b.status().label());
    }
}
