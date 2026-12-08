package library.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import library.db.DataAccessException;
import library.db.Database;
import library.model.Employee;

/** employees 표를 다룬다. */
public final class EmployeeDao {
    private final Database db;

    public EmployeeDao(Database db) {
        this.db = db;
    }

    public Optional<Employee> findById(int employeeId) {
        String sql = """
                SELECT e.EmployeeID, e.EmployeeName, e.DepartmentID, d.DepartmentName
                FROM employees e LEFT JOIN departments d ON e.DepartmentID = d.DepartmentID
                WHERE e.EmployeeID = ?
                """;
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, employeeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? Optional.of(new Employee(rs.getInt(1), rs.getString(2),
                                rs.getObject(3, Integer.class), rs.getString(4)))
                        : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DataAccessException("직원을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 직원의 부서가 인사 권한(departments.HRAccess)을 가졌는지. 없는 직원이면 false. */
    public boolean hasHrAccess(int employeeId) {
        String sql = """
                SELECT COUNT(*) FROM employees e JOIN departments d ON e.DepartmentID = d.DepartmentID
                WHERE e.EmployeeID = ? AND d.HRAccess = 1
                """;
        try (Connection c = db.open()) {
            return Jdbc.number(c, sql, employeeId) > 0;
        } catch (SQLException e) {
            throw new DataAccessException("인사 권한을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 모든 직원, 번호 순. 시설 담당 직원을 고를 때 쓴다. */
    public List<Employee> list() {
        String sql = """
                SELECT e.EmployeeID, e.EmployeeName, e.DepartmentID, d.DepartmentName
                FROM employees e LEFT JOIN departments d ON e.DepartmentID = d.DepartmentID
                ORDER BY e.EmployeeID
                """;
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Employee> found = new ArrayList<>();
            while (rs.next()) {
                found.add(new Employee(rs.getInt(1), rs.getString(2), rs.getObject(3, Integer.class), rs.getString(4)));
            }
            return found;
        } catch (SQLException e) {
            throw new DataAccessException("직원 목록을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }
}
