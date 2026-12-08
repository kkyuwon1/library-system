package library.dao;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import library.db.DataAccessException;
import library.db.Database;
import library.model.DesiredBook;

/** 희망 도서 신청(desiredbooks). 구비 처리는 도서 등록 트리거(trg_books_after_insert)가 한다. */
public final class DesiredBookDao {
    private static final String SELECT = """
            SELECT d.RequestID, d.MemberID, m.MemberName, d.Title, d.Author, d.Publisher, d.RequestDate,
                   d.Status, d.BookID, d.ProcessedDate, d.RejectReason
            FROM desiredbooks d LEFT JOIN members m ON m.MemberID = d.MemberID
            """;

    private final Database db;

    public DesiredBookDao(Database db) {
        this.db = db;
    }

    /** 신청을 저장하고 신청 번호를 돌려준다. */
    public int insert(String memberId, String title, String author, String publisher) {
        String sql = "INSERT INTO desiredbooks (MemberID, Title, Author, Publisher, RequestDate) "
                + "VALUES (?, ?, ?, ?, CURDATE())";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, memberId);
            ps.setString(2, title);
            ps.setString(3, author);
            ps.setString(4, publisher);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        } catch (SQLException e) {
            throw new DataAccessException("희망 도서를 신청하지 못했습니다: " + e.getMessage(), e);
        }
    }

    public Optional<DesiredBook> find(int requestId) {
        List<DesiredBook> found = query(SELECT + "WHERE d.RequestID = ?", ps -> ps.setInt(1, requestId));
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    /** 회원의 신청. 최근 순. */
    public List<DesiredBook> byMember(String memberId) {
        return query(SELECT + "WHERE d.MemberID = ? ORDER BY d.RequestDate DESC, d.RequestID DESC",
                ps -> ps.setString(1, memberId));
    }

    /** status 가 null 이면 전체. 대기 중은 오래된 순, 나머지는 최근 순. */
    public List<DesiredBook> list(String status) {
        if (status == null) {
            return query(SELECT + "ORDER BY d.Status = 'REQUESTED' DESC, d.RequestDate DESC, d.RequestID DESC",
                    ps -> { });
        }
        String order = "REQUESTED".equals(status) ? "d.RequestDate, d.RequestID" : "d.ProcessedDate DESC, d.RequestID DESC";
        return query(SELECT + "WHERE d.Status = ? ORDER BY " + order, ps -> ps.setString(1, status));
    }

    /** 회원의 대기 중 신청 수. */
    public int pendingCount(String memberId) {
        return count("SELECT COUNT(*) FROM desiredbooks WHERE MemberID = ? AND Status = 'REQUESTED'", memberId);
    }

    /** 같은 회원이 같은 도서(SameBook)로 대기 중인 신청이 있는지. */
    public boolean pendingSameBook(String memberId, String title, String author) {
        return count("SELECT COUNT(*) FROM desiredbooks WHERE MemberID = ? AND Status = 'REQUESTED' "
                + "AND SameBook(Title, Author, ?, ?)", memberId, title, author) > 0;
    }

    /** 대기 중인 신청을 반려한다. 대기 중이 아니었으면 false. */
    public boolean reject(int requestId, String reason) {
        String sql = "UPDATE desiredbooks SET Status = 'REJECTED', RejectReason = ?, ProcessedDate = CURDATE() "
                + "WHERE RequestID = ? AND Status = 'REQUESTED'";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, reason);
            ps.setInt(2, requestId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("반려하지 못했습니다: " + e.getMessage(), e);
        }
    }

    @FunctionalInterface
    private interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private int count(String sql, String... params) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        } catch (SQLException e) {
            throw new DataAccessException("희망 도서를 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private List<DesiredBook> query(String sql, Binder binder) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                List<DesiredBook> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(new DesiredBook(rs.getInt("RequestID"), rs.getString("MemberID"),
                            rs.getString("MemberName"), rs.getString("Title"), rs.getString("Author"),
                            rs.getString("Publisher"), date(rs.getDate("RequestDate")), rs.getString("Status"),
                            rs.getString("BookID"), date(rs.getDate("ProcessedDate")), rs.getString("RejectReason")));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("희망 도서를 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private static java.time.LocalDate date(Date d) {
        return d == null ? null : d.toLocalDate();
    }
}
