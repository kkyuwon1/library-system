package library.dao;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import library.db.Database;
import library.model.Event;
import library.model.EventApplicant;
import library.model.EventType;

/**
 * 행사 유형(eventtypes), 행사(events), 회원 신청(eventapplications).
 * 신청·변경은 서비스가 transaction(...) 안에서 행사 행을 잠근 뒤 Connection 메서드로 한다.
 */
public final class EventDao {
    private static final String EVENTS = """
            SELECT e.EventID, e.EventName, e.EventTypeID, t.EventTypeName, t.ParticipationCondition, e.Schedule,
                   e.StartTime, e.Location, e.RegistrationPeriod, e.NumberOfPeople,
                   (SELECT COUNT(*) FROM eventapplications a WHERE a.EventID = e.EventID) AS Applied
              FROM events e
              LEFT JOIN eventtypes t ON t.EventTypeID = e.EventTypeID
            """;
    private static final String TYPES =
            "SELECT EventTypeID, EventTypeName, ParticipationCondition, HoldingPeriod FROM eventtypes ";

    /** 내 신청: 행사와 신청 시각. */
    public record Application(Event event, LocalDateTime appliedAt) {
    }

    private final Database db;

    public EventDao(Database db) {
        this.db = db;
    }

    public <T> T transaction(Jdbc.Work<T> work) {
        return Jdbc.transaction(db, "행사를", work);
    }

    // ---------- 조회 ----------

    public List<EventType> types() {
        return Jdbc.query(db, "행사 유형을", TYPES + "ORDER BY EventTypeID", EventDao::type);
    }

    public Optional<EventType> type(int id) {
        return Jdbc.first(Jdbc.query(db, "행사 유형을", TYPES + "WHERE EventTypeID = ?", EventDao::type, id));
    }

    /** 오늘 이후(오늘 포함) 행사, 날짜·시각 순. */
    public List<Event> upcoming(LocalDate today) {
        return Jdbc.query(db, "행사를", EVENTS + "WHERE e.Schedule >= ? ORDER BY e.Schedule, e.StartTime, e.EventID",
                EventDao::event, today);
    }

    /** 모든 행사, 최근 날짜부터. */
    public List<Event> all() {
        return Jdbc.query(db, "행사를", EVENTS + "ORDER BY e.Schedule DESC, e.StartTime DESC, e.EventID DESC",
                EventDao::event);
    }

    public Optional<Event> event(int id) {
        return Jdbc.first(Jdbc.query(db, "행사를", EVENTS + "WHERE e.EventID = ?", EventDao::event, id));
    }

    /** 회원의 신청, 행사 날짜가 늦은 것부터. */
    public List<Application> applications(String memberId) {
        String sql = EVENTS.replace("FROM events e", ", x.AppliedAt FROM eventapplications x JOIN events e ON e.EventID = x.EventID")
                + "WHERE x.MemberID = ? ORDER BY e.Schedule DESC, e.EventID DESC";
        return Jdbc.query(db, "신청 내역을", sql, rs -> new Application(event(rs), time(rs.getTimestamp(12))), memberId);
    }

    public List<EventApplicant> applicants(int eventId) {
        return Jdbc.query(db, "신청자를", """
                SELECT a.MemberID, m.MemberName, m.PhoneNumber, a.AppliedAt
                  FROM eventapplications a LEFT JOIN members m ON m.MemberID = a.MemberID
                 WHERE a.EventID = ? ORDER BY a.AppliedAt, a.ApplicationID
                """, rs -> new EventApplicant(rs.getString(1), rs.getString(2), rs.getString(3), time(rs.getTimestamp(4))),
                eventId);
    }

    private static EventType type(ResultSet rs) throws SQLException {
        return new EventType(rs.getInt(1), rs.getString(2), rs.getString(3), date(rs.getDate(4)));
    }

    private static Event event(ResultSet rs) throws SQLException {
        Time start = rs.getTime(7);
        return new Event(rs.getInt(1), rs.getString(2), rs.getObject(3, Integer.class), rs.getString(4),
                rs.getString(5), date(rs.getDate(6)), start == null ? null : start.toLocalTime(), rs.getString(8),
                date(rs.getDate(9)), rs.getObject(10, Integer.class), rs.getInt(11));
    }

    private static LocalDate date(java.sql.Date d) {
        return d == null ? null : d.toLocalDate();
    }

    private static LocalDateTime time(Timestamp t) {
        return t == null ? null : t.toLocalDateTime();
    }

    // ---------- 트랜잭션 안 ----------

    /** 행사 행을 잠그고 지금 내용을 읽는다. */
    public Optional<Event> lockEvent(Connection c, int id) throws SQLException {
        if (Jdbc.query(c, "SELECT EventID FROM events WHERE EventID = ? FOR UPDATE", rs -> rs.getInt(1), id).isEmpty()) {
            return Optional.empty();
        }
        return Jdbc.first(Jdbc.query(c, EVENTS + "WHERE e.EventID = ?", EventDao::event, id));
    }

    /** 유형 행을 잠그고 지금 내용을 읽는다. */
    public Optional<EventType> lockType(Connection c, int id) throws SQLException {
        return Jdbc.first(Jdbc.query(c, TYPES + "WHERE EventTypeID = ? FOR UPDATE", EventDao::type, id));
    }

    /** 그 유형 행사의 가장 늦은 날짜 (없으면 null). */
    public LocalDate lastEventDate(Connection c, int typeId) throws SQLException {
        return Jdbc.first(Jdbc.query(c, "SELECT MAX(Schedule) FROM events WHERE EventTypeID = ?",
                rs -> date(rs.getDate(1)), typeId)).orElse(null);
    }

    public boolean hasApplied(Connection c, int eventId, String memberId) throws SQLException {
        return Jdbc.number(c, "SELECT COUNT(*) FROM eventapplications WHERE EventID = ? AND MemberID = ?",
                eventId, memberId) > 0;
    }

    public void insertApplication(Connection c, int eventId, String memberId, LocalDateTime at) throws SQLException {
        Jdbc.exec(c, "INSERT INTO eventapplications (EventID, MemberID, AppliedAt) VALUES (?, ?, ?)", eventId, memberId, at);
    }

    /** 지운 행 수. */
    public int deleteApplication(Connection c, int eventId, String memberId) throws SQLException {
        return Jdbc.exec(c, "DELETE FROM eventapplications WHERE EventID = ? AND MemberID = ?", eventId, memberId);
    }

    public int insertEvent(Connection c, String name, int typeId, LocalDate date, LocalTime start, String location,
                           LocalDate deadline, Integer capacity) throws SQLException {
        return Jdbc.insert(c, "INSERT INTO events (EventName, EventTypeID, Schedule, StartTime, Location, "
                + "RegistrationPeriod, NumberOfPeople) VALUES (?, ?, ?, ?, ?, ?, ?)",
                name, typeId, date, start, location, deadline, capacity);
    }

    public void updateEvent(Connection c, int id, String name, int typeId, LocalDate date, LocalTime start,
                            String location, LocalDate deadline, Integer capacity) throws SQLException {
        Jdbc.exec(c, "UPDATE events SET EventName = ?, EventTypeID = ?, Schedule = ?, StartTime = ?, Location = ?, "
                + "RegistrationPeriod = ?, NumberOfPeople = ? WHERE EventID = ?",
                name, typeId, date, start, location, deadline, capacity, id);
    }

    public void deleteEvent(Connection c, int id) throws SQLException {
        Jdbc.exec(c, "DELETE FROM events WHERE EventID = ?", id);
    }

    public int insertType(Connection c, String name, String condition, LocalDate holdingUntil) throws SQLException {
        int id = Jdbc.nextId(c, "eventtypes", "EventTypeID");
        Jdbc.exec(c, "INSERT INTO eventtypes (EventTypeID, EventTypeName, ParticipationCondition, HoldingPeriod) "
                + "VALUES (?, ?, ?, ?)", id, name, condition, holdingUntil);
        return id;
    }

    public void updateType(Connection c, int id, String name, String condition, LocalDate holdingUntil)
            throws SQLException {
        Jdbc.exec(c, "UPDATE eventtypes SET EventTypeName = ?, ParticipationCondition = ?, HoldingPeriod = ? "
                + "WHERE EventTypeID = ?", name, condition, holdingUntil, id);
    }
}
