package library.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import library.db.DataAccessException;
import library.db.Database;
import library.model.Facility;
import library.model.MediaInfo;
import library.model.MediaSeat;
import library.model.TeamRoomInfo;

/**
 * 직원의 시설 관리: libraryfacilities·availablerooms·teamroom·media·mediauseseat 의 등록·수정.
 * "남은 예약" = 끝나지 않은 예약(EndTime > now). 변경은 서비스가 ReservationDao.transaction 안에서 행을 잠근 뒤 한다.
 */
public final class FacilityDao {
    private static final String FACILITIES = """
            SELECT f.FacilityID, f.FacilityName, f.Location, f.ManagerID, e.EmployeeName,
                   a.TotalSeats, a.AvailableSeats,
                   (SELECT COUNT(*) FROM roomreservation r WHERE r.FacilityID = f.FacilityID AND r.EndTime > ?)
              FROM libraryfacilities f
              LEFT JOIN employees e ON e.EmployeeID = f.ManagerID
              LEFT JOIN availablerooms a ON a.FacilityID = f.FacilityID
            """;
    private static final String TEAM_ROOMS = """
            SELECT t.TeamRoomID, t.TeamRoomName, t.AvailableSeats, t.ReservationAvailable,
                   (SELECT COUNT(*) FROM teamroomreservation r WHERE r.TeamRoomID = t.TeamRoomID AND r.EndTime > ?)
              FROM teamroom t
            """;
    private static final String MEDIA = """
            SELECT m.MediaID, m.MediaType, m.MediaTitle, m.MediaAuthor, m.StorageLocation, m.RegistrationDate,
                   (SELECT COUNT(*) FROM mediauseseat s WHERE s.MediaType = m.MediaType),
                   (SELECT COUNT(*) FROM mediareservation r WHERE r.MediaID = m.MediaID AND r.EndTime > ?)
              FROM media m
            """;
    private static final String SEATS = """
            SELECT s.MediaRoomSeatNumber, s.MaterialRoomLocation, s.MediaType,
                   (SELECT COUNT(*) FROM mediaseatreservation r
                     WHERE r.MediaRoomSeatNumber = s.MediaRoomSeatNumber AND r.EndTime > ?)
              FROM mediauseseat s
            """;

    @FunctionalInterface
    private interface Row<T> {
        T map(ResultSet rs) throws SQLException;
    }

    private final Database db;

    public FacilityDao(Database db) {
        this.db = db;
    }

    // ---------- 조회 ----------

    public List<Facility> facilities(LocalDateTime now) {
        return query(FACILITIES + "ORDER BY f.FacilityID", FacilityDao::facility, now);
    }

    public Optional<Facility> facility(int id, LocalDateTime now) {
        return first(query(FACILITIES + "WHERE f.FacilityID = ?", FacilityDao::facility, now, id));
    }

    public List<TeamRoomInfo> teamRooms(LocalDateTime now) {
        return query(TEAM_ROOMS + "ORDER BY t.TeamRoomID", FacilityDao::teamRoom, now);
    }

    public Optional<TeamRoomInfo> teamRoom(int id, LocalDateTime now) {
        return first(query(TEAM_ROOMS + "WHERE t.TeamRoomID = ?", FacilityDao::teamRoom, now, id));
    }

    public List<MediaInfo> media(LocalDateTime now) {
        return query(MEDIA + "ORDER BY m.MediaID", FacilityDao::media, now);
    }

    public Optional<MediaInfo> mediaItem(int id, LocalDateTime now) {
        return first(query(MEDIA + "WHERE m.MediaID = ?", FacilityDao::media, now, id));
    }

    public List<MediaSeat> mediaSeats(LocalDateTime now) {
        return query(SEATS + "ORDER BY s.MediaRoomSeatNumber", FacilityDao::seat, now);
    }

    public Optional<MediaSeat> mediaSeat(int number, LocalDateTime now) {
        return first(query(SEATS + "WHERE s.MediaRoomSeatNumber = ?", FacilityDao::seat, now, number));
    }

    /** 자료와 감상 좌석에 쓰인 미디어 유형. 입력 칸의 보기로 쓴다. */
    public List<String> mediaTypes() {
        return query("SELECT MediaType FROM media WHERE MediaType IS NOT NULL "
                + "UNION SELECT MediaType FROM mediauseseat WHERE MediaType IS NOT NULL ORDER BY 1",
                rs -> rs.getString(1));
    }

    private static Facility facility(ResultSet rs) throws SQLException {
        return new Facility(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getObject(4, Integer.class),
                rs.getString(5), rs.getObject(6, Integer.class), rs.getObject(7, Integer.class), rs.getInt(8));
    }

    private static TeamRoomInfo teamRoom(ResultSet rs) throws SQLException {
        return new TeamRoomInfo(rs.getInt(1), rs.getString(2), rs.getInt(3), rs.getBoolean(4), rs.getInt(5));
    }

    private static MediaInfo media(ResultSet rs) throws SQLException {
        java.sql.Date registered = rs.getDate(6);
        return new MediaInfo(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                registered == null ? null : registered.toLocalDate(), rs.getInt(7), rs.getInt(8));
    }

    private static MediaSeat seat(ResultSet rs) throws SQLException {
        return new MediaSeat(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getInt(4));
    }

    // ---------- 잠금·검사 (트랜잭션 안) ----------

    /**
     * 표의 다음 번호(MAX + 1). 마지막 행까지 잠가 동시에 등록해도 번호가 겹치지 않는다.
     * 원본 번호 열은 다른 표의 외래키가 걸려 자동 증가로 바꿀 수 없어 이렇게 매긴다.
     */
    public int nextId(Connection c, String table, String column) throws SQLException {
        return count(c, "SELECT COALESCE(MAX(" + column + "), 0) + 1 FROM " + table + " FOR UPDATE");
    }

    public boolean lockFacility(Connection c, int id) throws SQLException {
        return lockedText(c, "SELECT FacilityName FROM libraryfacilities WHERE FacilityID = ? FOR UPDATE", id)
                .isPresent();
    }

    /** 미디어 자료를 잠그고 지금 유형을 돌려준다(유형이 비었으면 ""). 없으면 empty. */
    public Optional<String> lockMediaType(Connection c, int id) throws SQLException {
        return lockedText(c, "SELECT MediaType FROM media WHERE MediaID = ? FOR UPDATE", id);
    }

    /** 감상 좌석을 잠그고 지금 유형을 돌려준다(유형이 비었으면 ""). 없으면 empty. */
    public Optional<String> lockSeatType(Connection c, int number) throws SQLException {
        return lockedText(c, "SELECT MediaType FROM mediauseseat WHERE MediaRoomSeatNumber = ? FOR UPDATE", number);
    }

    /** 좌석 번호가 seats 보다 큰 남은 열람실 예약 수. */
    public int seatReservationsAbove(Connection c, int facilityId, int seats, LocalDateTime now) throws SQLException {
        return count(c, "SELECT COUNT(*) FROM roomreservation WHERE FacilityID = ? AND DeskNumber > ? AND EndTime > ?",
                facilityId, seats, now);
    }

    /** 인원이 capacity 보다 많은 남은 팀룸 예약 수. */
    public int headcountAbove(Connection c, int teamRoomId, int capacity, LocalDateTime now) throws SQLException {
        return count(c, "SELECT COUNT(*) FROM teamroomreservation WHERE TeamRoomID = ? AND Headcount > ? "
                + "AND EndTime > ?", teamRoomId, capacity, now);
    }

    public int remainingMedia(Connection c, int mediaId, LocalDateTime now) throws SQLException {
        return count(c, "SELECT COUNT(*) FROM mediareservation WHERE MediaID = ? AND EndTime > ?", mediaId, now);
    }

    public int remainingSeat(Connection c, int number, LocalDateTime now) throws SQLException {
        return count(c, "SELECT COUNT(*) FROM mediaseatreservation WHERE MediaRoomSeatNumber = ? AND EndTime > ?",
                number, now);
    }

    // ---------- 저장 (트랜잭션 안) ----------

    public void insertFacility(Connection c, int id, String name, String location, Integer managerId)
            throws SQLException {
        exec(c, "INSERT INTO libraryfacilities (FacilityID, FacilityName, Location, ManagerID) VALUES (?, ?, ?, ?)",
                id, name, location, managerId);
    }

    public void updateFacility(Connection c, int id, String name, String location, Integer managerId)
            throws SQLException {
        exec(c, "UPDATE libraryfacilities SET FacilityName = ?, Location = ?, ManagerID = ? WHERE FacilityID = ?",
                name, location, managerId, id);
    }

    /** 새 열람실: 모든 좌석이 빈 상태로 시작한다. */
    public void insertRoom(Connection c, int facilityId, int seats) throws SQLException {
        exec(c, "INSERT INTO availablerooms (FacilityID, TotalSeats, AvailableSeats) VALUES (?, ?, ?)",
                facilityId, seats, seats);
    }

    /** 좌석 수를 바꾸고 빈 좌석 수를 새 좌석 수 − 이용 중 좌석 수로 맞춘다. 이용 현황은 먼저 갱신해 둔다. */
    public void setRoomSeats(Connection c, int facilityId, int seats) throws SQLException {
        exec(c, "UPDATE availablerooms SET TotalSeats = ?, "
                + "AvailableSeats = ? - (SELECT COUNT(*) FROM occupiedrooms o WHERE o.FacilityID = ?) "
                + "WHERE FacilityID = ?", seats, seats, facilityId, facilityId);
    }

    public void insertTeamRoom(Connection c, int id, String name, int capacity, boolean open) throws SQLException {
        exec(c, "INSERT INTO teamroom (TeamRoomID, TeamRoomName, AvailableSeats, ReservationAvailable) "
                + "VALUES (?, ?, ?, ?)", id, name, capacity, open);
    }

    public void updateTeamRoom(Connection c, int id, String name, int capacity, boolean open) throws SQLException {
        exec(c, "UPDATE teamroom SET TeamRoomName = ?, AvailableSeats = ?, ReservationAvailable = ? "
                + "WHERE TeamRoomID = ?", name, capacity, open, id);
    }

    public void insertMedia(Connection c, int id, String type, String title, String author, String location,
                            LocalDate registered) throws SQLException {
        exec(c, "INSERT INTO media (MediaID, MediaType, MediaTitle, MediaAuthor, StorageLocation, RegistrationDate) "
                + "VALUES (?, ?, ?, ?, ?, ?)", id, type, title, author, location, registered);
    }

    public void updateMedia(Connection c, int id, String type, String title, String author, String location)
            throws SQLException {
        exec(c, "UPDATE media SET MediaType = ?, MediaTitle = ?, MediaAuthor = ?, StorageLocation = ? "
                + "WHERE MediaID = ?", type, title, author, location, id);
    }

    public void insertSeat(Connection c, int number, String location, String type) throws SQLException {
        exec(c, "INSERT INTO mediauseseat (MediaRoomSeatNumber, MaterialRoomLocation, MediaType) VALUES (?, ?, ?)",
                number, location, type);
    }

    public void updateSeat(Connection c, int number, String location, String type) throws SQLException {
        exec(c, "UPDATE mediauseseat SET MaterialRoomLocation = ?, MediaType = ? WHERE MediaRoomSeatNumber = ?",
                location, type, number);
    }

    // ---------- 도우미 ----------

    private <T> List<T> query(String sql, Row<T> row, Object... params) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ReservationDao.bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(row.map(rs));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("시설을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private static <T> Optional<T> first(List<T> found) {
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    private static Optional<String> lockedText(Connection c, String sql, int key) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                String value = rs.getString(1);
                return Optional.of(value == null ? "" : value);
            }
        }
    }

    private static int count(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ReservationDao.bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static void exec(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ReservationDao.bind(ps, params);
            ps.executeUpdate();
        }
    }
}
