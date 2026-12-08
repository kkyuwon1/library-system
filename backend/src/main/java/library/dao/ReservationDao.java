package library.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import library.db.DataAccessException;
import library.db.Database;
import library.model.Media;
import library.model.ReadingRoom;
import library.model.Reservation;
import library.model.ReservationKind;
import library.model.TeamRoom;
import library.model.TimeSlot;

/**
 * 시설 예약: 열람실 좌석(roomreservation, occupiedrooms), 팀룸, 미디어 자료와 감상 좌석.
 * 겹침 검사와 저장은 서비스가 transaction(...) 안에서 대상 행을 잠근 뒤 이 클래스의 Connection 메서드로 한다.
 * 시간대 겹침: 기존.StartTime < 새 끝 AND 기존.EndTime > 새 시작.
 */
public final class ReservationDao {
    /** 세 종류 예약을 같은 모양으로 모은 조회. 바깥에서 u.* 로 거른다. SortKey 는 같은 시각·종류 안의 순서(열람실·좌석 번호 순). */
    private static final String ALL = """
            SELECT * FROM (
              SELECT 'SEAT' AS Kind, r.ReservationID AS Id, r.MemberID, m.MemberName,
                     CONCAT(f.FacilityName, ' ', r.DeskNumber, '번') AS Place, NULL AS Detail,
                     r.StartTime, r.EndTime, r.FacilityID * 10000 + r.DeskNumber AS SortKey
                FROM roomreservation r
                JOIN libraryfacilities f ON f.FacilityID = r.FacilityID
                LEFT JOIN members m ON m.MemberID = r.MemberID
              UNION ALL
              SELECT 'TEAMROOM', t.ReservationID, t.MemberID, m.MemberName,
                     tr.TeamRoomName, CONCAT(t.Headcount, '명'), t.StartTime, t.EndTime, t.TeamRoomID
                FROM teamroomreservation t
                JOIN teamroom tr ON tr.TeamRoomID = t.TeamRoomID
                LEFT JOIN members m ON m.MemberID = t.MemberID
              UNION ALL
              SELECT 'MEDIA', x.ReservationID, x.MemberID, m.MemberName,
                     CONCAT(md.MediaType, ' 「', md.MediaTitle, '」'),
                     CONCAT('좌석 ', s.MediaRoomSeatNumber, '번'), x.StartTime, x.EndTime, x.MediaID
                FROM mediareservation x
                JOIN media md ON md.MediaID = x.MediaID
                LEFT JOIN mediaseatreservation s ON s.MediaReservationID = x.ReservationID
                LEFT JOIN members m ON m.MemberID = x.MemberID
            ) u
            """;

    private final Database db;

    public ReservationDao(Database db) {
        this.db = db;
    }

    // ---------- 트랜잭션 ----------

    @FunctionalInterface
    public interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    /** work 를 한 트랜잭션으로 실행한다. 예외가 나면 되돌린다 (서비스 예외도 그대로 다시 던짐). */
    public <T> T transaction(Work<T> work) {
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
            throw new DataAccessException("예약을 처리하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 같은 회원의 동시 예약을 줄 세운다. */
    public void lockMember(Connection c, String memberId) throws SQLException {
        lock(c, "SELECT MemberID FROM members WHERE MemberID = ? FOR UPDATE", memberId);
    }

    /**
     * 열람실 행을 잠그고 지금 좌석 수를 돌려준다. 잠근 뒤 읽은 값이라 직원이 동시에 바꾼 좌석 수도 반영된다.
     * 아래 lockTeamRoom·lockMedia 도 같다.
     */
    public int lockRoom(Connection c, int facilityId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT TotalSeats FROM availablerooms WHERE FacilityID = ? FOR UPDATE")) {
            ps.setInt(1, facilityId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public Optional<TeamRoom> lockTeamRoom(Connection c, int teamRoomId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT TeamRoomID, TeamRoomName, AvailableSeats, "
                + "ReservationAvailable FROM teamroom WHERE TeamRoomID = ? FOR UPDATE")) {
            ps.setInt(1, teamRoomId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? Optional.of(new TeamRoom(rs.getInt(1), rs.getString(2), rs.getInt(3), rs.getBoolean(4)))
                        : Optional.empty();
            }
        }
    }

    /** 미디어 자료 행을 잠그고 지금 유형을 돌려준다. */
    public Optional<String> lockMedia(Connection c, int mediaId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT MediaType FROM media WHERE MediaID = ? FOR UPDATE")) {
            ps.setInt(1, mediaId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.ofNullable(rs.getString(1)) : Optional.empty();
            }
        }
    }

    /** 같은 유형의 감상 좌석을 모두 잠근다 (좌석 자동 배정이 겹치지 않게). */
    public void lockMediaSeats(Connection c, String mediaType) throws SQLException {
        lock(c, "SELECT MediaRoomSeatNumber FROM mediauseseat WHERE MediaType = ? FOR UPDATE", mediaType);
    }

    private static void lock(Connection c, String sql, Object key) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, key);
            ps.executeQuery().close();
        }
    }

    // ---------- 열람실 ----------

    /** 리포트의 "시설 이용시간 종료 시 테이블 업데이트": 끝난 좌석을 빼고 시작된 예약을 넣는다. */
    public void refreshSeats(LocalDateTime now) {
        try (Connection c = db.open()) {
            refreshSeats(c, now);
        } catch (SQLException e) {
            throw new DataAccessException("좌석 이용 현황을 갱신하지 못했습니다: " + e.getMessage(), e);
        }
    }

    public void refreshSeats(Connection c, LocalDateTime now) throws SQLException {
        try (PreparedStatement ps = c.prepareCall("{CALL RefreshSeats(?)}")) {
            ps.setTimestamp(1, Timestamp.valueOf(now));
            ps.execute();
        }
    }

    public List<ReadingRoom> rooms() {
        return queryRooms("", null);
    }

    public Optional<ReadingRoom> room(int facilityId) {
        List<ReadingRoom> found = queryRooms("WHERE a.FacilityID = ?", facilityId);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    private List<ReadingRoom> queryRooms(String where, Integer id) {
        String sql = "SELECT a.FacilityID, f.FacilityName, f.Location, a.TotalSeats, a.AvailableSeats "
                + "FROM availablerooms a JOIN libraryfacilities f ON f.FacilityID = a.FacilityID "
                + where + " ORDER BY a.FacilityID";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (id != null) {
                ps.setInt(1, id);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<ReadingRoom> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(new ReadingRoom(rs.getInt(1), rs.getString(2), rs.getString(3),
                            rs.getInt(4), rs.getInt(5)));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("열람실을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 그 시간대에 예약이 있는 좌석 번호. */
    public List<Integer> takenSeats(int facilityId, LocalDateTime start, LocalDateTime end) {
        String sql = "SELECT DISTINCT DeskNumber FROM roomreservation "
                + "WHERE FacilityID = ? AND StartTime < ? AND EndTime > ? ORDER BY DeskNumber";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, facilityId);
            ps.setTimestamp(2, Timestamp.valueOf(end));
            ps.setTimestamp(3, Timestamp.valueOf(start));
            try (ResultSet rs = ps.executeQuery()) {
                List<Integer> seats = new ArrayList<>();
                while (rs.next()) {
                    seats.add(rs.getInt(1));
                }
                return seats;
            }
        } catch (SQLException e) {
            throw new DataAccessException("좌석을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    public boolean seatOverlaps(Connection c, int facilityId, int seat, LocalDateTime start, LocalDateTime end)
            throws SQLException {
        return exists(c, "SELECT 1 FROM roomreservation WHERE FacilityID = ? AND DeskNumber = ? "
                + "AND StartTime < ? AND EndTime > ?", facilityId, seat, end, start);
    }

    public boolean memberSeatOverlaps(Connection c, String memberId, LocalDateTime start, LocalDateTime end)
            throws SQLException {
        return exists(c, "SELECT 1 FROM roomreservation WHERE MemberID = ? AND StartTime < ? AND EndTime > ?",
                memberId, end, start);
    }

    public int insertSeat(Connection c, String memberId, int facilityId, int seat, LocalDateTime start,
                          LocalDateTime end) throws SQLException {
        return insert(c, "INSERT INTO roomreservation (MemberID, FacilityID, DeskNumber, StartTime, EndTime) "
                + "VALUES (?, ?, ?, ?, ?)", memberId, facilityId, seat, start, end);
    }

    // ---------- 팀룸 ----------

    public List<TeamRoom> teamRooms() {
        return queryTeamRooms("", null);
    }

    public Optional<TeamRoom> teamRoom(int teamRoomId) {
        List<TeamRoom> found = queryTeamRooms("WHERE TeamRoomID = ?", teamRoomId);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    private List<TeamRoom> queryTeamRooms(String where, Integer id) {
        String sql = "SELECT TeamRoomID, TeamRoomName, AvailableSeats, ReservationAvailable FROM teamroom "
                + where + " ORDER BY TeamRoomID";
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (id != null) {
                ps.setInt(1, id);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<TeamRoom> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(new TeamRoom(rs.getInt(1), rs.getString(2), rs.getInt(3), rs.getBoolean(4)));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("팀룸을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 그날 팀룸별 예약 시간대. */
    public List<TimeSlot> teamRoomSlots(LocalDate date) {
        return slots("SELECT TeamRoomID, StartTime, EndTime FROM teamroomreservation "
                + "WHERE StartTime >= ? AND StartTime < ? ORDER BY TeamRoomID, StartTime", null, date);
    }

    public boolean teamRoomOverlaps(Connection c, int teamRoomId, LocalDateTime start, LocalDateTime end)
            throws SQLException {
        return exists(c, "SELECT 1 FROM teamroomreservation WHERE TeamRoomID = ? AND StartTime < ? AND EndTime > ?",
                teamRoomId, end, start);
    }

    /** 그 회원이 그날 팀룸 예약을 이미 했는지. */
    public boolean memberHasTeamRoomOn(Connection c, String memberId, LocalDate date) throws SQLException {
        return exists(c, "SELECT 1 FROM teamroomreservation WHERE MemberID = ? AND StartTime >= ? AND StartTime < ?",
                memberId, date.atStartOfDay(), date.plusDays(1).atStartOfDay());
    }

    public int insertTeamRoom(Connection c, String memberId, int teamRoomId, LocalDate today, LocalDateTime start,
                              LocalDateTime end, int headcount) throws SQLException {
        return insert(c, "INSERT INTO teamroomreservation "
                        + "(TeamRoomID, MemberID, ReservationDate, StartTime, EndTime, Headcount) VALUES (?, ?, ?, ?, ?, ?)",
                teamRoomId, memberId, today, start, end, headcount);
    }

    // ---------- 미디어 ----------

    /** 제목·감독(저자)·유형 부분 검색. q 가 비면 전체. */
    public List<Media> media(String q) {
        String where = q == null ? "" : "WHERE MediaTitle LIKE ? OR MediaAuthor LIKE ? OR MediaType LIKE ? ";
        return queryMedia(where + "ORDER BY MediaType, MediaTitle", q == null ? null : "%" + q + "%");
    }

    public Optional<Media> mediaItem(int mediaId) {
        List<Media> found = queryMedia("WHERE MediaID = ?", mediaId);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    private List<Media> queryMedia(String tail, Object key) {
        String sql = "SELECT MediaID, MediaType, MediaTitle, MediaAuthor, StorageLocation, RegistrationDate FROM media "
                + tail;
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            int params = (int) sql.chars().filter(ch -> ch == '?').count();
            for (int i = 1; i <= params; i++) {
                ps.setObject(i, key);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<Media> found = new ArrayList<>();
                while (rs.next()) {
                    java.sql.Date reg = rs.getDate(6);
                    found.add(new Media(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), reg == null ? null : reg.toLocalDate()));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("미디어 자료를 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 그날 그 자료의 예약 시간대. */
    public List<TimeSlot> mediaSlots(int mediaId, LocalDate date) {
        return slots("SELECT MediaID, StartTime, EndTime FROM mediareservation "
                + "WHERE MediaID = ? AND StartTime >= ? AND StartTime < ? ORDER BY StartTime", mediaId, date);
    }

    public boolean mediaOverlaps(Connection c, int mediaId, LocalDateTime start, LocalDateTime end)
            throws SQLException {
        return exists(c, "SELECT 1 FROM mediareservation WHERE MediaID = ? AND StartTime < ? AND EndTime > ?",
                mediaId, end, start);
    }

    public boolean memberMediaOverlaps(Connection c, String memberId, LocalDateTime start, LocalDateTime end)
            throws SQLException {
        return exists(c, "SELECT 1 FROM mediareservation WHERE MemberID = ? AND StartTime < ? AND EndTime > ?",
                memberId, end, start);
    }

    /** 그 시간대에 비어 있는 같은 유형 감상 좌석 중 번호가 가장 작은 것. 없으면 null. */
    public Integer freeMediaSeat(Connection c, String mediaType, LocalDateTime start, LocalDateTime end)
            throws SQLException {
        String sql = "SELECT s.MediaRoomSeatNumber FROM mediauseseat s WHERE s.MediaType = ? AND NOT EXISTS ("
                + "SELECT 1 FROM mediaseatreservation r WHERE r.MediaRoomSeatNumber = s.MediaRoomSeatNumber "
                + "AND r.StartTime < ? AND r.EndTime > ?) ORDER BY s.MediaRoomSeatNumber LIMIT 1";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, mediaType, end, start);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : null;
            }
        }
    }

    /** 미디어 예약과 감상 좌석 예약을 함께 넣고 미디어 예약 번호를 돌려준다. */
    public int insertMedia(Connection c, String memberId, int mediaId, int seat, LocalDateTime start,
                           LocalDateTime end) throws SQLException {
        int id = insert(c, "INSERT INTO mediareservation (MemberID, MediaID, StartTime, EndTime) VALUES (?, ?, ?, ?)",
                memberId, mediaId, start, end);
        insert(c, "INSERT INTO mediaseatreservation (MediaReservationID, MemberID, MediaRoomSeatNumber, StartTime, "
                + "EndTime) VALUES (?, ?, ?, ?, ?)", id, memberId, seat, start, end);
        return id;
    }

    // ---------- 예약 조회·취소 ----------

    public Optional<Reservation> find(ReservationKind kind, int id) {
        List<Reservation> found = queryAll("WHERE u.Kind = ? AND u.Id = ?", kind.name(), id);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    /** 회원의 예약 중 since 이후에 끝나는 것. 시작 순. */
    public List<Reservation> byMember(String memberId, LocalDateTime since) {
        return queryAll("WHERE u.MemberID = ? AND u.EndTime > ? ORDER BY u.StartTime, u.Kind", memberId, since);
    }

    /** 그날 시작하는 모든 예약. 시작 순. */
    public List<Reservation> onDate(LocalDate date) {
        return queryAll("WHERE u.StartTime >= ? AND u.StartTime < ? ORDER BY u.StartTime, u.Kind, u.SortKey",
                date.atStartOfDay(), date.plusDays(1).atStartOfDay());
    }

    /** 시작 전 예약을 지운다. 이용 중 좌석 기록이 있으면 먼저 지운다 (트리거가 빈 좌석 수를 맞춤). */
    public void delete(Connection c, ReservationKind kind, int id) throws SQLException {
        switch (kind) {
            case SEAT -> {
                update(c, "DELETE FROM occupiedrooms WHERE ReservationID = ?", id);
                update(c, "DELETE FROM roomreservation WHERE ReservationID = ?", id);
            }
            case TEAMROOM -> update(c, "DELETE FROM teamroomreservation WHERE ReservationID = ?", id);
            case MEDIA -> {
                update(c, "DELETE FROM mediaseatreservation WHERE MediaReservationID = ?", id);
                update(c, "DELETE FROM mediareservation WHERE ReservationID = ?", id);
            }
        }
    }

    /** 이용 중 예약의 종료 시각을 end 로 당긴다. 열람실은 RefreshSeats 로 좌석을 돌려준다. */
    public void endAt(Connection c, ReservationKind kind, int id, LocalDateTime end) throws SQLException {
        switch (kind) {
            case SEAT -> {
                update(c, "UPDATE roomreservation SET EndTime = ? WHERE ReservationID = ?", end, id);
                refreshSeats(c, end);
            }
            case TEAMROOM -> update(c, "UPDATE teamroomreservation SET EndTime = ? WHERE ReservationID = ?", end, id);
            case MEDIA -> {
                update(c, "UPDATE mediareservation SET EndTime = ? WHERE ReservationID = ?", end, id);
                update(c, "UPDATE mediaseatreservation SET EndTime = ? WHERE MediaReservationID = ?", end, id);
            }
        }
    }

    private List<Reservation> queryAll(String where, Object... params) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(ALL + where)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<Reservation> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(new Reservation(ReservationKind.valueOf(rs.getString("Kind")), rs.getInt("Id"),
                            rs.getString("MemberID"), rs.getString("MemberName"), rs.getString("Place"),
                            rs.getString("Detail"), rs.getTimestamp("StartTime").toLocalDateTime(),
                            rs.getTimestamp("EndTime").toLocalDateTime()));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("예약을 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    // ---------- 공통 ----------

    private List<TimeSlot> slots(String sql, Integer ownerId, LocalDate date) {
        try (Connection c = db.open(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (ownerId == null) {
                bind(ps, date.atStartOfDay(), date.plusDays(1).atStartOfDay());
            } else {
                bind(ps, ownerId, date.atStartOfDay(), date.plusDays(1).atStartOfDay());
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<TimeSlot> found = new ArrayList<>();
                while (rs.next()) {
                    found.add(new TimeSlot(rs.getInt(1), rs.getTimestamp(2).toLocalDateTime(),
                            rs.getTimestamp(3).toLocalDateTime()));
                }
                return found;
            }
        } catch (SQLException e) {
            throw new DataAccessException("예약 시간대를 조회하지 못했습니다: " + e.getMessage(), e);
        }
    }

    private static boolean exists(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static int insert(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, params);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    private static void update(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            ps.executeUpdate();
        }
    }

    /** LocalDateTime·LocalDate 는 Timestamp·Date 로 바꿔 넣는다. */
    static void bind(PreparedStatement ps, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            Object p = params[i];
            if (p instanceof LocalDateTime t) {
                ps.setTimestamp(i + 1, Timestamp.valueOf(t));
            } else if (p instanceof LocalDate d) {
                ps.setDate(i + 1, java.sql.Date.valueOf(d));
            } else {
                ps.setObject(i + 1, p);
            }
        }
    }
}
