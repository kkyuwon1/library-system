package library.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import library.db.DataAccessException;
import library.db.Database;

/**
 * DAO 공통 도우미: 매개변수 넣기, 조회, 한 값 읽기, 실행, 트랜잭션, 다음 번호.
 * 서비스는 DAO 의 transaction(...) 에 {@link Work} 를 넘긴다. 나머지는 이 패키지 안에서만 쓴다.
 */
public final class Jdbc {
    @FunctionalInterface
    interface Row<T> {
        T map(ResultSet rs) throws SQLException;
    }

    /** 한 트랜잭션 안에서 할 일. */
    @FunctionalInterface
    public interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    private Jdbc() {
    }

    /** LocalDateTime·LocalDate·LocalTime 은 Timestamp·Date·Time 으로 바꿔 넣는다. */
    static void bind(PreparedStatement ps, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            Object p = params[i];
            if (p instanceof LocalDateTime t) {
                ps.setTimestamp(i + 1, Timestamp.valueOf(t));
            } else if (p instanceof LocalDate d) {
                ps.setDate(i + 1, java.sql.Date.valueOf(d));
            } else if (p instanceof LocalTime t) {
                ps.setTime(i + 1, java.sql.Time.valueOf(t));
            } else {
                ps.setObject(i + 1, p);
            }
        }
    }

    /** 새 연결로 조회한다. 실패하면 "{what}을(를) 조회하지 못했습니다" 오류. */
    static <T> List<T> query(Database db, String what, String sql, Row<T> row, Object... params) {
        try (Connection c = db.open()) {
            return query(c, sql, row, params);
        } catch (SQLException e) {
            throw new DataAccessException(what + " 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    static <T> List<T> query(Connection c, String sql, Row<T> row, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(row.map(rs));
                }
                return found;
            }
        }
    }

    static <T> Optional<T> first(List<T> found) {
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    /** 첫 줄 첫 칸의 정수 (COUNT 등). */
    static int number(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** 바뀐 행 수를 돌려준다. */
    static int exec(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            return ps.executeUpdate();
        }
    }

    /** 자동 증가 번호를 돌려준다. */
    static int insert(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, params);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    /**
     * 표의 다음 번호(MAX + 1). 마지막 행까지 잠가 동시에 등록해도 번호가 겹치지 않는다.
     * 다른 표의 외래키가 걸려 자동 증가로 바꿀 수 없는 원본 번호 열에 쓴다.
     */
    static int nextId(Connection c, String table, String column) throws SQLException {
        return number(c, "SELECT COALESCE(MAX(" + column + "), 0) + 1 FROM " + table + " FOR UPDATE");
    }

    /** work 를 한 트랜잭션으로 실행한다. 예외가 나면 되돌리고 그대로 다시 던진다(서비스 예외 포함). */
    static <T> T transaction(Database db, String what, Work<T> work) {
        try (Connection c = db.open()) {
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException(what + " 처리하지 못했습니다: " + e.getMessage(), e);
        }
    }
}
