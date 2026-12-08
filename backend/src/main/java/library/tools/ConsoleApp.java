package library.tools;

import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.List;
import java.util.Scanner;
import library.dao.BookDao;
import library.dao.LoanDao;
import library.db.DataAccessException;
import library.db.Database;
import library.db.DbConfig;
import library.model.Book;
import library.model.NewBook;

/** 기존 콘솔 프로그램 3개(검색, 신규 등록, 반납)를 메뉴 하나로 합친 것. */
public final class ConsoleApp {
    private static final String ROW = "%-7s %-26s %-18s %-14s %-7s %-14s %-12s %s%n";

    private ConsoleApp() {
    }

    public static void main(String[] args) {
        Database db = new Database(DbConfig.load(Path.of("db.properties")));
        BookDao books = new BookDao(db);
        LoanDao loans = new LoanDao(db);
        Charset charset = System.console() != null ? System.console().charset() : Charset.defaultCharset();
        Scanner in = new Scanner(System.in, charset);

        while (true) {
            System.out.println();
            System.out.println("1) 도서 검색   2) 신규 도서 등록   3) 도서 반납   0) 종료");
            System.out.print("선택: ");
            if (!in.hasNextLine()) {
                return;
            }
            String choice = in.nextLine().trim();
            try {
                switch (choice) {
                    case "1" -> search(in, books);
                    case "2" -> register(in, books);
                    case "3" -> giveBack(in, loans);
                    case "0" -> {
                        return;
                    }
                    default -> System.out.println("0~3 중에서 골라 주세요.");
                }
            } catch (DataAccessException e) {
                System.out.println("오류: " + e.getMessage());
            }
        }
    }

    private static String ask(Scanner in, String label) {
        System.out.print(label + ": ");
        return in.hasNextLine() ? in.nextLine().trim() : "";
    }

    private static String orDash(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }

    private static void search(Scanner in, BookDao books) {
        List<Book> found = books.search(ask(in, "검색어 (제목, 저자, 출판사 / 비우면 전체)"));
        if (found.isEmpty()) {
            System.out.println("검색 결과가 없습니다.");
            return;
        }
        System.out.printf(ROW, "도서ID", "제목", "저자", "출판사", "장르", "ISBN", "자료실", "상태");
        for (Book b : found) {
            System.out.printf(ROW, b.bookId(), orDash(b.title()), orDash(b.author()), orDash(b.publisher()),
                    orDash(b.genreName()), orDash(b.isbn()), orDash(b.storageRoom()), b.status().label());
        }
        System.out.println(found.size() + "권");
    }

    private static void register(Scanner in, BookDao books) {
        String id = ask(in, "도서ID");
        if (id.isEmpty()) {
            System.out.println("도서ID는 비울 수 없습니다.");
            return;
        }
        if (books.findById(id).isPresent()) {
            System.out.println("이미 있는 도서ID입니다: " + id);
            return;
        }
        String title = ask(in, "제목");
        String author = ask(in, "저자");
        String publisher = ask(in, "출판사");
        String isbn = ask(in, "ISBN (숫자 13자리)");
        String storageRoom = ask(in, "자료실");
        String genreText = ask(in, "장르ID (없으면 비움)");
        Integer genreId;
        try {
            genreId = genreText.isEmpty() ? null : Integer.valueOf(genreText);
        } catch (NumberFormatException e) {
            System.out.println("장르ID는 숫자여야 합니다.");
            return;
        }
        books.insert(new NewBook(id, isbn, title, author, publisher, storageRoom, genreId));
        System.out.println("등록했습니다: " + id);
    }

    private static void giveBack(Scanner in, LoanDao loans) {
        String id = ask(in, "도서ID");
        System.out.println(loans.returnBook(id) ? "반납 처리했습니다: " + id : "대출 중인 도서가 아닙니다: " + id);
    }
}
