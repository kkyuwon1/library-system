package library.dao;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import library.db.DataAccessException;
import library.db.Database;
import library.model.BorrowCheck;
import library.model.Loan;
import library.model.PastLoan;

/**
 * 대출 관련 표(borrowedbooks, loanhistory, unreturnedbooks, latemembers)와
 * 저장 프로그램(CheckCanBorrow, ExtendLoan, RefreshOverdue, 반납 트리거)을 다룬다.
 */
public final class LoanDao {
    private static final String SELECT_LOANS = """
            SELECT br.BookID, b.Title, br.MemberID, m.MemberName, br.BorrowDate, br.DueDate, br.RenewCount,
                   DATEDIFF(br.DueDate, CURDATE()) AS daysLeft
            FROM borrowedbooks br
            JOIN books b ON b.BookID = br.BookID
            LEFT JOIN members m ON m.MemberID = br.MemberID
            """;

    private final Database db;

    public LoanDao(Database db) {
        this.db = db;
    }

    /**
     * 회원이 더 빌릴 수 있으면 대출을 기록하고 OK 를 돌려준다. 못 빌리면 그 이유.
     * 같은 회원이 동시에 두 번 빌려 한도를 넘지 않도록 회원 줄을 잠근 채 확인하고 기록한다.
     *
     * @return OK 이면 기록됨. 그 밖에는 아무것도 바꾸지 않음.
     * @throws BookAlreadyBorrowedException 그 사이 다른 사람이 같은 책을 빌려 간 경우
     */
    public BorrowCheck borrow(String memberId, String bookId, int maxBooks, int loanDays) {
        try (Connection c = db.open()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement lock = c.prepareStatement(
                        "SELECT MemberID FROM members WHERE MemberID = ? FOR UPDATE")) {
                    lock.setString(1, memberId);
                    lock.executeQuery().close();
                }
                BorrowCheck check = checkCanBorrow(c, memberId, maxBooks);
                if (check == BorrowCheck.OK) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO borrowedbooks (BookID, BorrowDate, DueDate, MemberID, RenewCount) "
                                    + "VALUES (?, CURDATE(), CURDATE() + INTERVAL ? DAY, ?, 0)")) {
                        ps.setString(1, bookId);
                        ps.setInt(2, loanDays);
                        ps.setString(3, memberId);
                        ps.executeUpdate();
                    }
                }
                c.commit();
                return check;
            } catch (SQLIntegrityConstraintViolationException e) {
                c.rollback();
                throw new BookAlreadyBorrowedException(bookId, e);
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("대출을 처리하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 이미 대출 중인 책을 빌리려 할 때. */
    public static final class BookAlreadyBorrowedException extends RuntimeException {
        public BookAlreadyBorrowedException(String bookId, Throwable cause) {
            super("이미 대출 중인 도서: " + bookId, cause);
        }
    }

    public BorrowCheck checkCanBorrow(String memberId, int maxBooks) {
        try (Connection c = db.open()) {
            return checkCanBorrow(c, memberId, maxBooks);
        } catch (SQLException e) {
            throw new DataAccessException("대출 가능 여부를 확인하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private static BorrowCheck checkCanBorrow(Connection c, String memberId, int maxBooks) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT CheckCanBorrow(?, ?)")) {
            ps.setString(1, memberId);
            ps.setInt(2, maxBooks);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return BorrowCheck.valueOf(rs.getString(1));
            }
        }
    }

    /**
     * ExtendLoan 프로시저로 반납 예정일을 늦춘다.
     *
     * @return OK, NOT_BORROWED, OVERDUE, PENALTY, LIMIT 중 하나
     */
    public String extend(String bookId, int days, int maxRenewals) {
        try (Connection c = db.open(); CallableStatement cs = c.prepareCall("{CALL ExtendLoan(?, ?, ?, ?)}")) {
            cs.setString(1, bookId);
            cs.setInt(2, days);
            cs.setInt(3, maxRenewals);
            cs.registerOutParameter(4, Types.VARCHAR);
            cs.execute();
            return cs.getString(4);
        } catch (SQLException e) {
            throw new DataAccessException("연장을 처리하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 대출 중인 도서를 반납 처리한다. 대출 중이 아니었으면 false. 뒤처리는 반납 트리거가 한다. */
    public boolean returnBook(String bookId) {
        String sql = "DELETE FROM borrowedbooks WHERE BookID = ?";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bookId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("반납을 처리하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** RefreshOverdue 프로시저: 연체 목록과 대출 정지 목록을 오늘 날짜에 맞춘다. */
    public void refreshOverdue() {
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            st.execute("CALL RefreshOverdue()");
        } catch (SQLException e) {
            throw new DataAccessException("연체 목록을 갱신하지 못했습니다: " + e.getMessage(), e);
        }
    }

    public Optional<Loan> findByBook(String bookId) {
        List<Loan> found = loans(SELECT_LOANS + "WHERE br.BookID = ?", bookId);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    /** 회원이 대출 중인 책. 반납 예정일이 이른 순. */
    public List<Loan> byMember(String memberId) {
        return loans(SELECT_LOANS + "WHERE br.MemberID = ? ORDER BY br.DueDate, br.BookID", memberId);
    }

    /** 미반납(연체) 목록 unreturnedbooks 에 오른 대출. 오래 밀린 순. 먼저 refreshOverdue() 를 부를 것. */
    public List<Loan> overdue() {
        return loans(SELECT_LOANS + "JOIN unreturnedbooks u ON u.BookID = br.BookID ORDER BY br.DueDate, br.BookID");
    }

    /** 회원의 지난 대출. 최근 반납 순, 최대 limit 건. */
    public List<PastLoan> history(String memberId, int limit) {
        String sql = """
                SELECT h.LoanID, h.BookID, b.Title, h.MemberID, h.BorrowDate, h.DueDate, h.ReturnDate,
                       h.OverdueDays, h.RenewCount
                FROM loanhistory h JOIN books b ON b.BookID = h.BookID
                WHERE h.MemberID = ?
                ORDER BY h.ReturnDate DESC, h.LoanID DESC
                LIMIT ?
                """;
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, memberId);
            ps.setInt(2, limit);
            return pastLoans(ps);
        } catch (SQLException e) {
            throw new DataAccessException("대출 이력을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 이 책의 가장 최근 반납 기록. */
    public Optional<PastLoan> lastReturn(String bookId) {
        String sql = """
                SELECT h.LoanID, h.BookID, b.Title, h.MemberID, h.BorrowDate, h.DueDate, h.ReturnDate,
                       h.OverdueDays, h.RenewCount
                FROM loanhistory h JOIN books b ON b.BookID = h.BookID
                WHERE h.BookID = ?
                ORDER BY h.LoanID DESC
                LIMIT 1
                """;
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, bookId);
            List<PastLoan> found = pastLoans(ps);
            return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
        } catch (SQLException e) {
            throw new DataAccessException("반납 기록을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 대출 정지 중이면 다시 빌릴 수 있는 날. 정지 중이 아니면 비어 있음. */
    public Optional<LocalDate> penaltyUntil(String memberId) {
        String sql = "SELECT PenaltyDueDate FROM latemembers WHERE MemberID = ? AND PenaltyDueDate > CURDATE()";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getDate(1).toLocalDate()) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("대출 정지 여부를 확인하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private List<Loan> loans(String sql, String... params) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<Loan> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(new Loan(rs.getString("BookID"), rs.getString("Title"), rs.getString("MemberID"),
                            rs.getString("MemberName"), date(rs.getDate("BorrowDate")), date(rs.getDate("DueDate")),
                            rs.getInt("RenewCount"), rs.getInt("daysLeft")));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("대출 목록을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private static List<PastLoan> pastLoans(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            List<PastLoan> found = new ArrayList<>();
            while (rs.next()) {
                found.add(new PastLoan(rs.getInt("LoanID"), rs.getString("BookID"), rs.getString("Title"),
                        rs.getString("MemberID"), date(rs.getDate("BorrowDate")), date(rs.getDate("DueDate")),
                        date(rs.getDate("ReturnDate")), rs.getInt("OverdueDays"), rs.getInt("RenewCount")));
            }
            return found;
        }
    }

    private static LocalDate date(Date d) {
        return d == null ? null : d.toLocalDate();
    }
}
