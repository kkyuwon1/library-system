package library.dao;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import library.db.DataAccessException;
import library.db.Database;
import library.model.BookStatus;
import library.model.PopularBook;
import library.model.Recommendation;

/** 사서 추천(recommendedbooks)과 인기 도서(TopBorrowedBooks 프로시저). */
public final class RecommendationDao {
    private static final String SELECT = """
            SELECT r.BookID, b.Title, b.Author, b.Publisher, g.GenreName, r.EmployeeID, e.EmployeeName,
                   r.Comment, r.RecommendDate,
                   (br.BookID IS NOT NULL) AS borrowed, (ub.BookID IS NOT NULL) AS unborrowable,
                   (lb.BookID IS NOT NULL) AS lost
            FROM recommendedbooks r
            JOIN books b ON b.BookID = r.BookID
            LEFT JOIN bookgenres g ON g.GenreID = b.GenreID
            LEFT JOIN employees e ON e.EmployeeID = r.EmployeeID
            LEFT JOIN borrowedbooks br ON br.BookID = r.BookID
            LEFT JOIN unborrowablebooks ub ON ub.BookID = r.BookID
            LEFT JOIN lostbooks lb ON lb.BookID = r.BookID
            """;

    private final Database db;

    public RecommendationDao(Database db) {
        this.db = db;
    }

    /** 최근 추천 순. */
    public List<Recommendation> list() {
        return query(SELECT + "ORDER BY r.RecommendDate DESC, r.BookID", null);
    }

    public Optional<Recommendation> find(String bookId) {
        List<Recommendation> found = query(SELECT + "WHERE r.BookID = ?", bookId);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    /** 추천한다. 이미 추천된 책이면 추천자·한 줄 평·날짜를 새로 쓴다. */
    public void upsert(String bookId, int employeeId, String comment) {
        String sql = "INSERT INTO recommendedbooks (BookID, EmployeeID, Comment, RecommendDate) "
                + "VALUES (?, ?, ?, CURDATE()) "
                + "ON DUPLICATE KEY UPDATE EmployeeID = ?, Comment = ?, RecommendDate = CURDATE()";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bookId);
            ps.setInt(2, employeeId);
            ps.setString(3, comment);
            ps.setInt(4, employeeId);
            ps.setString(5, comment);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("추천을 저장하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 추천을 해제한다. 추천돼 있지 않았으면 false. */
    public boolean delete(String bookId) {
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("DELETE FROM recommendedbooks WHERE BookID = ?")) {
            ps.setString(1, bookId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("추천을 해제하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** TopBorrowedBooks 프로시저: 최근 months 개월 대출 횟수 상위 limit 개. */
    public List<PopularBook> popular(int months, int limit) {
        try (Connection c = db.open(); CallableStatement cs = c.prepareCall("{CALL TopBorrowedBooks(?, ?)}")) {
            cs.setInt(1, months);
            cs.setInt(2, limit);
            try (ResultSet rs = cs.executeQuery()) {
                List<PopularBook> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(new PopularBook(found.size() + 1, rs.getString("BookID"), rs.getString("Title"),
                            rs.getString("Author"), rs.getInt("LoanCount")));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("인기 도서를 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private List<Recommendation> query(String sql, String param) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (param != null) {
                ps.setString(1, param);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<Recommendation> found = new ArrayList<>();
                while (rs.next()) {
                    BookStatus status = rs.getBoolean("lost") ? BookStatus.LOST
                            : rs.getBoolean("unborrowable") ? BookStatus.UNBORROWABLE
                            : rs.getBoolean("borrowed") ? BookStatus.BORROWED
                            : BookStatus.AVAILABLE;
                    Date date = rs.getDate("RecommendDate");
                    found.add(new Recommendation(rs.getString("BookID"), rs.getString("Title"), rs.getString("Author"),
                            rs.getString("Publisher"), rs.getString("GenreName"), status, rs.getInt("EmployeeID"),
                            rs.getString("EmployeeName"), rs.getString("Comment"),
                            date == null ? null : date.toLocalDate()));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("추천 도서를 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }
}
