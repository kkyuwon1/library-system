package library.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import library.TestDatabase;
import org.junit.jupiter.api.Test;

class SchemaInstallerTest {

    @Test
    void refusesTheOriginalClassDatabase() {
        DbConfig legacy = new DbConfig("localhost", 3306, "LibraryDB", "root", "x");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new SchemaInstaller(new Database(legacy), Path.of("..", "sql")));
        assertTrue(e.getMessage().contains("librarydb"), e.getMessage());
    }

    @Test
    void installsOriginal31TablesPlusLoanHistoryAndEventApplications() throws SQLException {
        Database db = TestDatabase.fresh();
        assertTrue(db.config().name().endsWith("_test"));
        assertEquals(33, count(db, "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = ?"));
        assertEquals(1, count(db, "SELECT COUNT(*) FROM information_schema.TABLES "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = 'loanhistory'"));
    }

    @Test
    void installsRoutinesAndReturnTrigger() throws SQLException {
        Database db = TestDatabase.fresh();
        assertEquals(1, count(db, "SELECT COUNT(*) FROM information_schema.ROUTINES "
                + "WHERE ROUTINE_SCHEMA = ? AND ROUTINE_TYPE = 'FUNCTION' AND ROUTINE_NAME = 'CheckCanBorrow'"));
        assertEquals(3, count(db, "SELECT COUNT(*) FROM information_schema.ROUTINES "
                + "WHERE ROUTINE_SCHEMA = ? AND ROUTINE_TYPE = 'PROCEDURE' "
                + "AND ROUTINE_NAME IN ('ExtendLoan', 'RefreshOverdue', 'UpdateMemberInfo')"));
        assertEquals(1, count(db, "SELECT COUNT(*) FROM information_schema.TRIGGERS "
                + "WHERE TRIGGER_SCHEMA = ? AND TRIGGER_NAME = 'trg_borrowedbooks_after_delete'"));
    }

    @Test
    void installsPhase2bRoutinesAndColumns() throws SQLException {
        Database db = TestDatabase.fresh();
        assertEquals(1, count(db, "SELECT COUNT(*) FROM information_schema.TRIGGERS "
                + "WHERE TRIGGER_SCHEMA = ? AND TRIGGER_NAME = 'trg_books_after_insert'"));
        assertEquals(3, count(db, "SELECT COUNT(*) FROM information_schema.ROUTINES WHERE ROUTINE_SCHEMA = ? "
                + "AND ROUTINE_NAME IN ('CheckBookStock', 'TopBorrowedBooks', 'SameBook')"));
        assertEquals(1, count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND TABLE_NAME = 'desiredbooks' AND COLUMN_NAME = 'RequestID' AND EXTRA LIKE '%auto_increment%'"));
        assertEquals(0, count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND TABLE_NAME = 'recommendedbooks' AND COLUMN_NAME IN ('Title', 'Author')"));
        assertEquals(1, count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND TABLE_NAME = 'donatedbooks' AND COLUMN_NAME = 'DonationDate'"));
    }

    @Test
    void installsPhase3ReservationTablesAndRoutines() throws SQLException {
        Database db = TestDatabase.fresh();
        assertEquals(1, count(db, "SELECT COUNT(*) FROM information_schema.ROUTINES WHERE ROUTINE_SCHEMA = ? "
                + "AND ROUTINE_NAME = 'RefreshSeats'"));
        assertEquals(2, count(db, "SELECT COUNT(*) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = ? "
                + "AND TRIGGER_NAME IN ('trg_occupiedrooms_after_insert', 'trg_occupiedrooms_after_delete')"));
        assertEquals(4, count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND COLUMN_NAME = 'ReservationID' AND EXTRA LIKE '%auto_increment%' AND TABLE_NAME IN "
                + "('roomreservation', 'teamroomreservation', 'mediareservation', 'mediaseatreservation')"));
        assertEquals(1, count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND TABLE_NAME = 'teamroomreservation' AND COLUMN_NAME = 'StartTime'"));
        assertEquals("datetime", text(db, "SELECT DATA_TYPE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND TABLE_NAME = 'mediaseatreservation' AND COLUMN_NAME = 'StartTime'"));
        assertEquals(0, count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND TABLE_NAME = 'availablerooms' AND COLUMN_NAME IN ('RoomName', 'SeatNumber')"));
    }

    @Test
    void installsPhase4EventAndLostItemColumns() throws SQLException {
        Database db = TestDatabase.fresh();
        assertEquals(3, count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND EXTRA LIKE '%auto_increment%' AND ((TABLE_NAME = 'events' AND COLUMN_NAME = 'EventID') "
                + "OR (TABLE_NAME = 'lostitems' AND COLUMN_NAME = 'LostItemID') "
                + "OR (TABLE_NAME = 'eventapplications' AND COLUMN_NAME = 'ApplicationID'))"));
        assertEquals(2, count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND TABLE_NAME = 'events' AND COLUMN_NAME IN ('StartTime', 'Location')"));
        assertEquals(3, count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND TABLE_NAME = 'lostitems' AND COLUMN_NAME IN ('Status', 'ProcessedDate', 'Note')"));
        assertEquals(1, count(db, "SELECT COUNT(*) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = ? "
                + "AND TRIGGER_NAME = 'trg_eventapplications_before_insert'"));
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            assertThrows(SQLException.class, () -> st.executeUpdate("INSERT INTO lostitems (Type, Status) VALUES ('우산', 'LOST')"));
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO events (EventName, Schedule, RegistrationPeriod) VALUES ('x', '2030-01-01', '2030-01-02')"));
        }
    }

    @Test
    void installsPhase4HrTables() throws SQLException {
        Database db = TestDatabase.fresh();
        assertEquals(0, count(db, "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = ? "
                + "AND TABLE_NAME = 'managers'"));
        assertEquals(1, count(db, "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = ? "
                + "AND TABLE_NAME = 'volunteeractivities'"));
        assertEquals("VacationID", text(db, "SELECT COLUMN_NAME FROM information_schema.KEY_COLUMN_USAGE "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = 'employeevacationusage' AND CONSTRAINT_NAME = 'PRIMARY'"));
        assertEquals("employees", text(db, "SELECT REFERENCED_TABLE_NAME FROM information_schema.KEY_COLUMN_USAGE "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = 'publicserviceworkers' AND COLUMN_NAME = 'EmployeeID' "
                + "AND REFERENCED_TABLE_NAME IS NOT NULL"));
        assertEquals(0, count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ? "
                + "AND ((TABLE_NAME = 'volunteer' AND COLUMN_NAME IN ('VolunteerDate', 'RecognizedHours', 'Department')) "
                + "OR (TABLE_NAME = 'publicserviceworkers' AND COLUMN_NAME = 'Department'))"));
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            // 일수가 기간과 어긋남, 기간 겹침(트리거)
            assertThrows(SQLException.class, () -> st.executeUpdate("INSERT INTO employeevacationusage "
                    + "(EmployeeID, VacationStartDate, VacationEndDate, VacationDays) VALUES (9001, '2030-01-01', '2030-01-02', 5)"));
            st.executeUpdate("INSERT INTO employeevacationusage "
                    + "(EmployeeID, VacationStartDate, VacationEndDate, VacationDays) VALUES (9001, '2030-01-01', '2030-01-02', 2)");
            SQLException overlap = assertThrows(SQLException.class, () -> st.executeUpdate("INSERT INTO employeevacationusage "
                    + "(EmployeeID, VacationStartDate, VacationEndDate, VacationDays) VALUES (9001, '2030-01-02', '2030-01-02', 1)"));
            assertTrue(overlap.getMessage().contains("휴가 기간이 겹칩니다"), overlap.getMessage());
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO publicserviceworkers (PublicServiceWorkerName, EmployeeID) VALUES ('유령 담당', 7777)"));
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "UPDATE employees SET Salary = -1 WHERE EmployeeID = 9001"));
        }
    }

    @Test
    void facilityManagerMustBeAnEmployee() throws SQLException {
        Database db = TestDatabase.fresh();
        assertEquals("employees", text(db, "SELECT REFERENCED_TABLE_NAME FROM information_schema.KEY_COLUMN_USAGE "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = 'libraryfacilities' AND COLUMN_NAME = 'ManagerID' "
                + "AND REFERENCED_TABLE_NAME IS NOT NULL"));
        try (Connection c = db.open(); Statement st = c.createStatement()) {
            st.executeUpdate("INSERT INTO libraryfacilities (FacilityID, FacilityName, ManagerID) VALUES (50, '무담당', NULL)");
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO libraryfacilities (FacilityID, FacilityName, ManagerID) VALUES (51, '유령', 7777)"));
        }
    }

    private static String text(Database db, String sql) throws SQLException {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, db.config().name());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getString(1);
            }
        }
    }

    private static int count(Database db, String sql) throws SQLException {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, db.config().name());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    @Test
    void isbnColumnHoldsThirteenDigits() throws SQLException {
        Database db = TestDatabase.fresh();
        String sql = "SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS "
                + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = 'books' AND COLUMN_NAME = 'ISBN'";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, db.config().name());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertEquals("varchar", rs.getString(1));
                assertEquals(13, rs.getInt(2));
            }
        }
    }

    @Test
    void fixtureIsLoaded() throws SQLException {
        Database db = TestDatabase.fresh();
        try (Connection c = db.open();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM books");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            assertEquals(6, rs.getInt(1));
        }
    }
}
