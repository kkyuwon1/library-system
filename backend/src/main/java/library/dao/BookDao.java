package library.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import library.db.DataAccessException;
import library.db.Database;
import library.model.Book;
import library.model.BookStatus;
import library.model.Donation;
import library.model.NewBook;

/** books 표와 도서 상태(대출 중, 대출 불가, 분실)를 다룬다. */
public final class BookDao {
    private static final String SELECT_BOOKS = """
            SELECT b.BookID, b.ISBN, b.Title, b.Author, b.Publisher, b.StorageRoom, b.GenreID, g.GenreName,
                   (br.BookID IS NOT NULL) AS borrowed,
                   (ub.BookID IS NOT NULL) AS unborrowable,
                   (lb.BookID IS NOT NULL) AS lost
            FROM books b
            LEFT JOIN bookgenres g ON b.GenreID = g.GenreID
            LEFT JOIN borrowedbooks br ON b.BookID = br.BookID
            LEFT JOIN unborrowablebooks ub ON b.BookID = ub.BookID
            LEFT JOIN lostbooks lb ON b.BookID = lb.BookID
            """;

    private final Database db;

    public BookDao(Database db) {
        this.db = db;
    }

    /** 도서ID 가 검색어와 같거나, 제목·저자·출판사에 검색어가 들어 있는 도서. 검색어가 비어 있으면 전체. */
    public List<Book> search(String keyword) {
        return search(keyword, null);
    }

    /** search(keyword) 와 같되, genreId 가 있으면 그 장르의 도서만. */
    public List<Book> search(String keyword, Integer genreId) {
        String kw = keyword == null ? "" : keyword.trim();
        List<String> conditions = new ArrayList<>();
        if (!kw.isEmpty()) {
            conditions.add("(b.BookID = ? OR b.Title LIKE ? OR b.Author LIKE ? OR b.Publisher LIKE ?)");
        }
        if (genreId != null) {
            conditions.add("b.GenreID = ?");
        }
        String sql = SELECT_BOOKS
                + (conditions.isEmpty() ? "" : "WHERE " + String.join(" AND ", conditions) + " ")
                + "ORDER BY b.Title, b.BookID";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            if (!kw.isEmpty()) {
                String pattern = "%" + escapeLike(kw) + "%";
                ps.setString(i++, kw);
                ps.setString(i++, pattern);
                ps.setString(i++, pattern);
                ps.setString(i++, pattern);
            }
            if (genreId != null) {
                ps.setInt(i, genreId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<Book> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(toBook(rs));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("도서를 검색하지 못했습니다: " + e.getMessage(), e);
        }
    }

    public Optional<Book> findById(String bookId) {
        String sql = SELECT_BOOKS + "WHERE b.BookID = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bookId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(toBook(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("도서를 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 도서를 등록한다. 도서ID 가 이미 있거나 없는 장르이면 DataAccessException. */
    public void insert(NewBook book) {
        String sql = "INSERT INTO books (BookID, ISBN, Title, Author, Publisher, StorageRoom, GenreID) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, book.bookId());
            ps.setString(2, book.isbn());
            ps.setString(3, book.title());
            ps.setString(4, book.author());
            ps.setString(5, book.publisher());
            ps.setString(6, book.storageRoom());
            ps.setObject(7, book.genreId(), Types.INTEGER);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("도서를 등록하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 도서 정보를 고친다 (도서ID 는 그대로). 고친 줄이 없으면 false. */
    public boolean update(NewBook book) {
        String sql = "UPDATE books SET ISBN = ?, Title = ?, Author = ?, Publisher = ?, StorageRoom = ?, GenreID = ? "
                + "WHERE BookID = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, book.isbn());
            ps.setString(2, book.title());
            ps.setString(3, book.author());
            ps.setString(4, book.publisher());
            ps.setString(5, book.storageRoom());
            ps.setObject(6, book.genreId(), Types.INTEGER);
            ps.setString(7, book.bookId());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("도서를 수정하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 분류명. 없으면 null. */
    public String classification(String bookId) {
        return oneString("SELECT ClassificationName FROM bookclassification WHERE BookID = ?", bookId);
    }

    /** 분류명을 넣거나 바꾼다. name 이 null 이면 지운다. */
    public void setClassification(String bookId, String name) {
        String sql = name == null
                ? "DELETE FROM bookclassification WHERE BookID = ?"
                : "INSERT INTO bookclassification (BookID, ClassificationName) VALUES (?, ?) "
                        + "ON DUPLICATE KEY UPDATE ClassificationName = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bookId);
            if (name != null) {
                ps.setString(2, name);
                ps.setString(3, name);
            }
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("분류를 저장하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 대출 불가 사유. 대출 불가가 아니면 null. */
    public String unborrowableReason(String bookId) {
        return oneString("SELECT Reason FROM unborrowablebooks WHERE BookID = ?", bookId);
    }

    public java.time.LocalDate lostDate(String bookId) {
        String v = oneString("SELECT LostDate FROM lostbooks WHERE BookID = ?", bookId);
        return v == null ? null : java.time.LocalDate.parse(v);
    }

    /**
     * 대출 가능·대출 불가·분실 중 하나로 바꾼다. 두 표를 한 트랜잭션에서 고친다.
     * 대출 중 여부는 부르는 쪽이 먼저 확인한다.
     */
    public void changeStatus(String bookId, BookStatus status, String reason) {
        try (Connection c = db.open()) {
            c.setAutoCommit(false);
            try {
                for (String table : new String[] {"unborrowablebooks", "lostbooks"}) {
                    try (PreparedStatement ps = c.prepareStatement("DELETE FROM " + table + " WHERE BookID = ?")) {
                        ps.setString(1, bookId);
                        ps.executeUpdate();
                    }
                }
                String insert = switch (status) {
                    case UNBORROWABLE -> "INSERT INTO unborrowablebooks (BookID, Reason) VALUES (?, ?)";
                    case LOST -> "INSERT INTO lostbooks (BookID, LostDate) VALUES (?, CURDATE())";
                    case AVAILABLE -> null;
                    case BORROWED -> throw new IllegalArgumentException("대출 중 상태는 대출 처리로만 바뀐다");
                };
                if (insert != null) {
                    try (PreparedStatement ps = c.prepareStatement(insert)) {
                        ps.setString(1, bookId);
                        if (status == BookStatus.UNBORROWABLE) {
                            ps.setString(2, reason);
                        }
                        ps.executeUpdate();
                    }
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("도서 상태를 바꾸지 못했습니다: " + e.getMessage(), e);
        }
    }

    public void insertDonation(String bookId, String donorId) {
        String sql = "INSERT INTO donatedbooks (BookID, DonorID, DonationDate) VALUES (?, ?, CURDATE())";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bookId);
            ps.setString(2, donorId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("기증 기록을 저장하지 못했습니다: " + e.getMessage(), e);
        }
    }

    public Optional<Donation> donation(String bookId) {
        String sql = "SELECT d.BookID, d.DonorID, m.MemberName, d.DonationDate FROM donatedbooks d "
                + "LEFT JOIN members m ON m.MemberID = d.DonorID WHERE d.BookID = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bookId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                java.sql.Date date = rs.getDate(4);
                return Optional.of(new Donation(rs.getString(1), rs.getString(2), rs.getString(3),
                        date == null ? null : date.toLocalDate()));
            }
        } catch (SQLException e) {
            throw new DataAccessException("기증 기록을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 같은 도서(SameBook: 도서명, 저자가 있으면 저자까지) 소장 권수. author 가 null 이면 도서명만 본다. */
    public int countSameBook(String title, String author) {
        return oneInt("SELECT COUNT(*) FROM books WHERE SameBook(Title, Author, ?, ?)", title, author);
    }

    /** CheckBookStock 함수: 같은 도서 중 대출 가능 권수. */
    public int availableSameBook(String title, String author) {
        return oneInt("SELECT CheckBookStock(?, ?)", title, author);
    }

    /** 지금까지 대출 횟수 (반납된 대출 + 대출 중). */
    public int loanCount(String bookId) {
        return oneInt("SELECT (SELECT COUNT(*) FROM loanhistory WHERE BookID = ?) "
                + "+ (SELECT COUNT(*) FROM borrowedbooks WHERE BookID = ?)", bookId, bookId);
    }

    private String oneString(String sql, String param) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("도서 정보를 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private int oneInt(String sql, String... params) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        } catch (SQLException e) {
            throw new DataAccessException("도서 정보를 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** LIKE 에서 특별한 뜻을 가진 글자(%, _, \)를 글자 그대로 찾도록 바꾼다. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static Book toBook(ResultSet rs) throws SQLException {
        BookStatus status = rs.getBoolean("lost") ? BookStatus.LOST
                : rs.getBoolean("unborrowable") ? BookStatus.UNBORROWABLE
                : rs.getBoolean("borrowed") ? BookStatus.BORROWED
                : BookStatus.AVAILABLE;
        return new Book(rs.getString("BookID"), rs.getString("ISBN"), rs.getString("Title"),
                rs.getString("Author"), rs.getString("Publisher"), rs.getString("StorageRoom"),
                rs.getObject("GenreID", Integer.class), rs.getString("GenreName"), status);
    }
}
