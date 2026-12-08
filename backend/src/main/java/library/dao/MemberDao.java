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
import library.model.Member;
import library.model.MemberSummary;

/** members 표를 다룬다. */
public final class MemberDao {
    /** 회원 목록 필터. */
    public enum Filter {
        ALL(""),
        BORROWING("HAVING borrowed > 0 "),
        OVERDUE("HAVING overdue > 0 "),
        PENALTY("HAVING penalty IS NOT NULL ");

        private final String having;

        Filter(String having) {
            this.having = having;
        }
    }

    private final Database db;

    public MemberDao(Database db) {
        this.db = db;
    }

    /** 회원ID 로 찾는다. 대소문자는 구분하지 않고, 돌려주는 ID 는 저장된 그대로다. */
    public Optional<Member> findById(String memberId) {
        String sql = "SELECT MemberID, MemberName, PhoneNumber FROM members WHERE MemberID = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? Optional.of(new Member(rs.getString(1), rs.getString(2), rs.getString(3)))
                        : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("회원을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /**
     * 회원 목록과 대출 현황. 검색어는 회원ID 와 같거나 이름·연락처에 들어 있으면 맞는다.
     */
    public List<MemberSummary> list(String keyword, Filter filter) {
        String kw = keyword == null ? "" : keyword.strip();
        String sql = """
                SELECT m.MemberID, m.MemberName, m.PhoneNumber,
                       COUNT(br.BookID) AS borrowed,
                       COALESCE(SUM(br.DueDate < CURDATE()), 0) AS overdue,
                       lm.PenaltyDueDate AS penalty
                FROM members m
                LEFT JOIN borrowedbooks br ON br.MemberID = m.MemberID
                LEFT JOIN latemembers lm ON lm.MemberID = m.MemberID AND lm.PenaltyDueDate > CURDATE()
                """
                + (kw.isEmpty() ? "" : "WHERE m.MemberID = ? OR m.MemberName LIKE ? OR m.PhoneNumber LIKE ? ")
                + "GROUP BY m.MemberID, m.MemberName, m.PhoneNumber, lm.PenaltyDueDate "
                + filter.having
                + "ORDER BY m.MemberID";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (!kw.isEmpty()) {
                String pattern = "%" + kw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                ps.setString(1, kw);
                ps.setString(2, pattern);
                ps.setString(3, pattern);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<MemberSummary> found = new ArrayList<>();
                while (rs.next()) {
                    Date penalty = rs.getDate("penalty");
                    found.add(new MemberSummary(rs.getString("MemberID"), rs.getString("MemberName"),
                            rs.getString("PhoneNumber"), rs.getInt("borrowed"), rs.getInt("overdue"),
                            penalty == null ? null : penalty.toLocalDate()));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("회원 목록을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    public void insert(Member member) {
        String sql = "INSERT INTO members (MemberID, MemberName, PhoneNumber) VALUES (?, ?, ?)";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, member.memberId());
            ps.setString(2, member.memberName());
            ps.setString(3, member.phoneNumber());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("회원을 등록하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** UpdateMemberInfo 프로시저로 이름과 연락처를 바꾼다. */
    public void update(Member member) {
        try (Connection c = db.open(); CallableStatement cs = c.prepareCall("{CALL UpdateMemberInfo(?, ?, ?)}")) {
            cs.setString(1, member.memberId());
            cs.setString(2, member.memberName());
            cs.setString(3, member.phoneNumber());
            cs.execute();
        } catch (SQLException e) {
            throw new DataAccessException("회원 정보를 수정하지 못했습니다: " + e.getMessage(), e);
        }
    }
}
