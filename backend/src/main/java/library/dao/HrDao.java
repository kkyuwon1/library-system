package library.dao;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import library.db.Database;
import library.model.Department;
import library.model.EmployeeInfo;
import library.model.Vacation;

/** 인사: 부서(departments), 직원(employees), 휴가 사용 내역(employeevacationusage). */
public final class HrDao {
    private static final String DEPARTMENTS = """
            SELECT d.DepartmentID, d.DepartmentName, d.DepartmentLocation, d.HRAccess,
                   (SELECT COUNT(*) FROM employees e WHERE e.DepartmentID = d.DepartmentID)
            FROM departments d
            """;
    private static final String EMPLOYEES = """
            SELECT e.EmployeeID, e.EmployeeName, e.DepartmentID, d.DepartmentName, e.Salary
            FROM employees e LEFT JOIN departments d ON e.DepartmentID = d.DepartmentID
            """;
    private static final String VACATIONS = """
            SELECT v.VacationID, v.EmployeeID, e.EmployeeName, v.VacationStartDate, v.VacationEndDate,
                   v.VacationDays, v.VacationReason
            FROM employeevacationusage v JOIN employees e ON v.EmployeeID = e.EmployeeID
            """;

    private final Database db;

    public HrDao(Database db) {
        this.db = db;
    }

    public <T> T transaction(Jdbc.Work<T> work) {
        return Jdbc.transaction(db, "인사 정보를", work);
    }

    // 부서

    public List<Department> departments() {
        return Jdbc.query(db, "부서를", DEPARTMENTS + "ORDER BY d.DepartmentID", HrDao::department);
    }

    public Optional<Department> department(int id) {
        return Jdbc.first(Jdbc.query(db, "부서를", DEPARTMENTS + "WHERE d.DepartmentID = ?", HrDao::department, id));
    }

    public boolean lockDepartment(Connection c, int id) throws SQLException {
        return Jdbc.number(c, "SELECT COUNT(*) FROM departments WHERE DepartmentID = ? FOR UPDATE", id) > 0;
    }

    /** 이름이 같은 다른 부서가 있는지. exceptId 는 수정 중인 부서(없으면 0). */
    public boolean departmentNameTaken(Connection c, String name, int exceptId) throws SQLException {
        return Jdbc.number(c, "SELECT COUNT(*) FROM departments WHERE DepartmentName = ? AND DepartmentID <> ?",
                name, exceptId) > 0;
    }

    public int insertDepartment(Connection c, String name, String location) throws SQLException {
        int id = Jdbc.nextId(c, "departments", "DepartmentID");
        Jdbc.exec(c, "INSERT INTO departments (DepartmentID, DepartmentName, DepartmentLocation) VALUES (?, ?, ?)",
                id, name, location);
        return id;
    }

    public void updateDepartment(Connection c, int id, String name, String location) throws SQLException {
        Jdbc.exec(c, "UPDATE departments SET DepartmentName = ?, DepartmentLocation = ? WHERE DepartmentID = ?",
                name, location, id);
    }

    // 직원

    public List<EmployeeInfo> employees() {
        return Jdbc.query(db, "직원을", EMPLOYEES + "ORDER BY e.EmployeeID", HrDao::employee);
    }

    public Optional<EmployeeInfo> employee(int id) {
        return Jdbc.first(Jdbc.query(db, "직원을", EMPLOYEES + "WHERE e.EmployeeID = ?", HrDao::employee, id));
    }

    public Optional<EmployeeInfo> lockEmployee(Connection c, int id) throws SQLException {
        return Jdbc.first(Jdbc.query(c, EMPLOYEES + "WHERE e.EmployeeID = ? FOR UPDATE OF e", HrDao::employee, id));
    }

    public int insertEmployee(Connection c, String name, int departmentId, BigDecimal salary) throws SQLException {
        int id = Jdbc.nextId(c, "employees", "EmployeeID");
        Jdbc.exec(c, "INSERT INTO employees (EmployeeID, EmployeeName, DepartmentID, Salary) VALUES (?, ?, ?, ?)",
                id, name, departmentId, salary);
        return id;
    }

    public void updateEmployee(Connection c, int id, String name, int departmentId, BigDecimal salary)
            throws SQLException {
        Jdbc.exec(c, "UPDATE employees SET EmployeeName = ?, DepartmentID = ?, Salary = ? WHERE EmployeeID = ?",
                name, departmentId, salary, id);
    }

    // 휴가

    /** @param employeeId null 이면 모든 직원. 시작일이 늦은 것부터. */
    public List<Vacation> vacations(Integer employeeId) {
        String order = "ORDER BY v.VacationStartDate DESC, v.VacationID DESC";
        return employeeId == null
                ? Jdbc.query(db, "휴가를", VACATIONS + order, HrDao::vacation)
                : Jdbc.query(db, "휴가를", VACATIONS + "WHERE v.EmployeeID = ? " + order, HrDao::vacation, employeeId);
    }

    public Optional<Vacation> vacation(int id) {
        return Jdbc.first(Jdbc.query(db, "휴가를", VACATIONS + "WHERE v.VacationID = ?", HrDao::vacation, id));
    }

    /** 같은 직원의 휴가 중 [start, end] 와 하루라도 겹치는 것. */
    public Optional<Vacation> overlapping(Connection c, int employeeId, LocalDate start, LocalDate end)
            throws SQLException {
        return Jdbc.first(Jdbc.query(c, VACATIONS + "WHERE v.EmployeeID = ? AND v.VacationStartDate <= ? "
                + "AND v.VacationEndDate >= ? ORDER BY v.VacationStartDate", HrDao::vacation, employeeId, end, start));
    }

    public int insertVacation(Connection c, int employeeId, LocalDate start, LocalDate end, int days, String reason)
            throws SQLException {
        return Jdbc.insert(c, "INSERT INTO employeevacationusage (EmployeeID, VacationStartDate, VacationEndDate, "
                + "VacationDays, VacationReason) VALUES (?, ?, ?, ?, ?)", employeeId, start, end, days, reason);
    }

    public int deleteVacation(Connection c, int id) throws SQLException {
        return Jdbc.exec(c, "DELETE FROM employeevacationusage WHERE VacationID = ?", id);
    }

    private static Department department(ResultSet rs) throws SQLException {
        return new Department(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getInt(5));
    }

    private static EmployeeInfo employee(ResultSet rs) throws SQLException {
        return new EmployeeInfo(rs.getInt(1), rs.getString(2), rs.getObject(3, Integer.class), rs.getString(4),
                rs.getBigDecimal(5));
    }

    private static Vacation vacation(ResultSet rs) throws SQLException {
        return new Vacation(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getDate(4).toLocalDate(),
                rs.getDate(5).toLocalDate(), rs.getInt(6), rs.getString(7));
    }
}
