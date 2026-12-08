package library.dao;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import library.db.Database;
import library.model.PublicServiceWorker;
import library.model.Volunteer;
import library.model.VolunteerActivity;

/** 사회복무요원(publicserviceworkers), 자원봉사자(volunteer)와 활동 기록(volunteeractivities). */
public final class WorkerDao {
    private static final String WORKERS = """
            SELECT w.WorkerID, w.PublicServiceWorkerName, w.PhoneNumber, w.WorkingHours, w.ServiceStartDate,
                   w.ServicePeriod, w.EmployeeID, e.EmployeeName, d.DepartmentName
            FROM publicserviceworkers w
              JOIN employees e ON w.EmployeeID = e.EmployeeID
              LEFT JOIN departments d ON e.DepartmentID = d.DepartmentID
            """;
    private static final String VOLUNTEERS = """
            SELECT v.WorkerID, v.VolunteerName, v.PhoneNumber, v.Manager, e.EmployeeName, d.DepartmentName,
                   (SELECT COUNT(*) FROM volunteeractivities a WHERE a.WorkerID = v.WorkerID),
                   (SELECT COALESCE(SUM(TIME_TO_SEC(a.RecognizedHours)), 0) DIV 60
                      FROM volunteeractivities a WHERE a.WorkerID = v.WorkerID),
                   (SELECT MAX(a.ActivityDate) FROM volunteeractivities a WHERE a.WorkerID = v.WorkerID)
            FROM volunteer v
              JOIN employees e ON v.Manager = e.EmployeeID
              LEFT JOIN departments d ON e.DepartmentID = d.DepartmentID
            """;
    private static final String ACTIVITIES =
            "SELECT ActivityID, WorkerID, ActivityDate, RecognizedHours, Description FROM volunteeractivities ";

    private final Database db;

    public WorkerDao(Database db) {
        this.db = db;
    }

    public <T> T transaction(Jdbc.Work<T> work) {
        return Jdbc.transaction(db, "인력 정보를", work);
    }

    /** 담당 직원으로 고를 수 있는지(있는 직원인지). 직원 행을 공유 잠금한다. */
    public boolean employeeExists(Connection c, int employeeId) throws SQLException {
        return Jdbc.number(c, "SELECT COUNT(*) FROM employees WHERE EmployeeID = ? FOR SHARE", employeeId) > 0;
    }

    // 사회복무요원

    public List<PublicServiceWorker> workers() {
        return Jdbc.query(db, "사회복무요원을", WORKERS + "ORDER BY w.WorkerID", WorkerDao::worker);
    }

    public Optional<PublicServiceWorker> worker(int id) {
        return Jdbc.first(Jdbc.query(db, "사회복무요원을", WORKERS + "WHERE w.WorkerID = ?", WorkerDao::worker, id));
    }

    public boolean lockWorker(Connection c, int id) throws SQLException {
        return Jdbc.number(c, "SELECT COUNT(*) FROM publicserviceworkers WHERE WorkerID = ? FOR UPDATE", id) > 0;
    }

    public int insertWorker(Connection c, PublicServiceWorker w) throws SQLException {
        return Jdbc.insert(c, "INSERT INTO publicserviceworkers (PublicServiceWorkerName, PhoneNumber, WorkingHours, "
                + "ServiceStartDate, ServicePeriod, EmployeeID) VALUES (?, ?, ?, ?, ?, ?)",
                w.name(), w.phone(), w.workingHours(), w.startDate(), w.endDate(), w.employeeId());
    }

    public void updateWorker(Connection c, PublicServiceWorker w) throws SQLException {
        Jdbc.exec(c, "UPDATE publicserviceworkers SET PublicServiceWorkerName = ?, PhoneNumber = ?, WorkingHours = ?, "
                + "ServiceStartDate = ?, ServicePeriod = ?, EmployeeID = ? WHERE WorkerID = ?",
                w.name(), w.phone(), w.workingHours(), w.startDate(), w.endDate(), w.employeeId(), w.workerId());
    }

    // 자원봉사자

    public List<Volunteer> volunteers() {
        return Jdbc.query(db, "자원봉사자를", VOLUNTEERS + "ORDER BY v.WorkerID", WorkerDao::volunteer);
    }

    public Optional<Volunteer> volunteer(int id) {
        return Jdbc.first(Jdbc.query(db, "자원봉사자를", VOLUNTEERS + "WHERE v.WorkerID = ?", WorkerDao::volunteer, id));
    }

    public boolean lockVolunteer(Connection c, int id) throws SQLException {
        return Jdbc.number(c, "SELECT COUNT(*) FROM volunteer WHERE WorkerID = ? FOR UPDATE", id) > 0;
    }

    public int insertVolunteer(Connection c, String name, String phone, int managerId) throws SQLException {
        return Jdbc.insert(c, "INSERT INTO volunteer (VolunteerName, PhoneNumber, Manager) VALUES (?, ?, ?)",
                name, phone, managerId);
    }

    public void updateVolunteer(Connection c, int id, String name, String phone, int managerId) throws SQLException {
        Jdbc.exec(c, "UPDATE volunteer SET VolunteerName = ?, PhoneNumber = ?, Manager = ? WHERE WorkerID = ?",
                name, phone, managerId, id);
    }

    // 활동 기록

    /** 한 봉사자의 활동, 최근 날짜부터. */
    public List<VolunteerActivity> activities(int volunteerId) {
        return Jdbc.query(db, "활동 기록을", ACTIVITIES + "WHERE WorkerID = ? ORDER BY ActivityDate DESC",
                WorkerDao::activity, volunteerId);
    }

    public Optional<VolunteerActivity> activity(int id) {
        return Jdbc.first(Jdbc.query(db, "활동 기록을", ACTIVITIES + "WHERE ActivityID = ?", WorkerDao::activity, id));
    }

    public boolean hasActivity(Connection c, int volunteerId, LocalDate date) throws SQLException {
        return Jdbc.number(c, "SELECT COUNT(*) FROM volunteeractivities WHERE WorkerID = ? AND ActivityDate = ?",
                volunteerId, date) > 0;
    }

    public int insertActivity(Connection c, int volunteerId, LocalDate date, LocalTime hours, String description)
            throws SQLException {
        return Jdbc.insert(c, "INSERT INTO volunteeractivities (WorkerID, ActivityDate, RecognizedHours, Description) "
                + "VALUES (?, ?, ?, ?)", volunteerId, date, hours, description);
    }

    public int deleteActivity(Connection c, int id) throws SQLException {
        return Jdbc.exec(c, "DELETE FROM volunteeractivities WHERE ActivityID = ?", id);
    }

    private static LocalDate date(ResultSet rs, int i) throws SQLException {
        java.sql.Date d = rs.getDate(i);
        return d == null ? null : d.toLocalDate();
    }

    private static LocalTime time(ResultSet rs, int i) throws SQLException {
        java.sql.Time t = rs.getTime(i);
        return t == null ? null : t.toLocalTime();
    }

    private static PublicServiceWorker worker(ResultSet rs) throws SQLException {
        return new PublicServiceWorker(rs.getInt(1), rs.getString(2), rs.getString(3), time(rs, 4), date(rs, 5),
                date(rs, 6), rs.getInt(7), rs.getString(8), rs.getString(9));
    }

    private static Volunteer volunteer(ResultSet rs) throws SQLException {
        return new Volunteer(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getString(5),
                rs.getString(6), rs.getInt(7), rs.getInt(8), date(rs, 9));
    }

    private static VolunteerActivity activity(ResultSet rs) throws SQLException {
        return new VolunteerActivity(rs.getInt(1), rs.getInt(2), rs.getDate(3).toLocalDate(), time(rs, 4),
                rs.getString(5));
    }
}
