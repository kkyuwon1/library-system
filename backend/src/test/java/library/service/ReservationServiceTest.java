package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import library.TestDatabase;
import library.db.Database;
import library.model.ReadingRoom;
import library.model.Reservation;
import library.model.ReservationKind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** 지금 = 2030-01-07(월) 10:30 으로 고정. fixture: 열람실 1(10석)·2(4석), 팀룸 A(6)·B(4)·C(예약 불가), DVD 2·블루레이 1, 감상 좌석 DVD 1·블루레이 1. */
class ReservationServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2030, 1, 7);

    /** 테스트 중에 시각을 옮길 수 있는 시계. */
    private static final class MovableClock extends Clock {
        private LocalDateTime now;

        MovableClock(LocalDateTime now) {
            this.now = now;
        }

        void set(LocalDateTime t) {
            now = t;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.toInstant(ZoneOffset.UTC);
        }
    }

    private Database db;
    private MovableClock clock;
    private ReservationService service;

    @BeforeEach
    void setUp() {
        db = TestDatabase.fresh();
        clock = new MovableClock(TODAY.atTime(10, 30));
        service = new ReservationService(db, clock);
    }

    private static LocalDateTime at(int plusDays, int hour) {
        return TODAY.plusDays(plusDays).atTime(hour, 0);
    }

    // ---------- 열람실 ----------

    @Test
    void seatReservationStartingNowOccupiesTheSeat() {
        Reservation r = service.reserveSeat("M001", 1, 3, at(0, 10), 2);

        assertEquals(ReservationKind.SEAT, r.kind());
        assertEquals("시험열람실1 3번", r.place());
        assertEquals(at(0, 12), r.end());
        ReadingRoom room = service.rooms().get(0);
        assertEquals(9, room.availableSeats());
        assertEquals(List.of(3), service.takenSeats(1, at(0, 11), 1));
    }

    @Test
    void seatTimeRules() {
        assertCode("OUT_OF_RANGE", () -> service.reserveSeat("M001", 1, 1, at(2, 10), 1));
        assertCode("PAST_TIME", () -> service.reserveSeat("M001", 1, 1, at(0, 9), 1));
        assertCode("INVALID_INPUT", () -> service.reserveSeat("M001", 1, 1, at(1, 10), 5));
        assertCode("INVALID_INPUT", () -> service.reserveSeat("M001", 1, 1, at(1, 20), 3));
        assertCode("INVALID_INPUT", () -> service.reserveSeat("M001", 1, 1, at(1, 8), 2));
        assertCode("INVALID_INPUT", () -> service.reserveSeat("M001", 1, 1, TODAY.plusDays(1).atTime(10, 30), 1));
        assertCode("INVALID_INPUT", () -> service.reserveSeat("M001", 1, 11, at(1, 10), 1));
        assertCode("ROOM_NOT_FOUND", () -> service.reserveSeat("M001", 9, 1, at(1, 10), 1));
    }

    @Test
    void seatAndMemberOverlapsAreRejected() {
        service.reserveSeat("M001", 1, 5, at(1, 10), 3);

        assertCode("SEAT_TAKEN", () -> service.reserveSeat("M002", 1, 5, at(1, 12), 2));
        assertCode("TIME_OVERLAP", () -> service.reserveSeat("M001", 2, 1, at(1, 11), 1));
        // 끝나는 시각에 시작하면 겹치지 않는다.
        service.reserveSeat("M002", 1, 5, at(1, 13), 2);
        service.reserveSeat("M001", 2, 1, at(1, 13), 1);
    }

    @Test
    void seatIsReleasedWhenUseTimeEnds() throws SQLException {
        service.reserveSeat("M001", 1, 3, at(0, 10), 1);
        assertEquals(9, service.rooms().get(0).availableSeats());

        clock.set(at(0, 11));
        assertEquals(10, service.rooms().get(0).availableSeats());
        assertEquals(0, count("SELECT COUNT(*) FROM occupiedrooms"));
    }

    // ---------- 팀룸 ----------

    @Test
    void teamRoomRules() {
        Reservation r = service.reserveTeamRoom("M001", 1, at(3, 14), 2, 4);
        assertEquals("시험팀룸A", r.place());
        assertEquals("4명", r.detail());

        assertCode("ROOM_TAKEN", () -> service.reserveTeamRoom("M002", 1, at(3, 15), 1, 2));
        assertCode("DAILY_LIMIT", () -> service.reserveTeamRoom("M001", 2, at(3, 18), 1, 2));
        assertCode("ROOM_CLOSED", () -> service.reserveTeamRoom("M002", 3, at(3, 10), 1, 2));
        assertCode("INVALID_INPUT", () -> service.reserveTeamRoom("M002", 2, at(3, 10), 1, 5));
        assertCode("INVALID_INPUT", () -> service.reserveTeamRoom("M002", 2, at(3, 10), 1, 1));
        assertCode("INVALID_INPUT", () -> service.reserveTeamRoom("M002", 2, at(3, 10), 4, 2));
        assertCode("OUT_OF_RANGE", () -> service.reserveTeamRoom("M002", 2, at(7, 10), 1, 2));

        ReservationService.TeamRoomDay day = service.teamRooms(TODAY.plusDays(3));
        assertEquals(3, day.rooms().size());
        assertEquals(1, day.slots().size());
        assertEquals(at(3, 16), day.slots().get(0).end());
    }

    // ---------- 미디어 ----------

    @Test
    void mediaReservationAssignsASeatOfTheSameType() {
        Reservation r = service.reserveMedia("M001", 3, at(1, 15), 2);
        assertEquals("블루레이 「시험영화3」", r.place());
        assertEquals("좌석 2번", r.detail());
        assertEquals(1, service.mediaSlots(3, TODAY.plusDays(1)).size());
    }

    @Test
    void mediaRules() {
        service.reserveMedia("M001", 1, at(1, 15), 2);

        assertCode("MEDIA_TAKEN", () -> service.reserveMedia("M002", 1, at(1, 16), 1));
        assertCode("TIME_OVERLAP", () -> service.reserveMedia("M001", 3, at(1, 16), 1));
        // DVD 좌석은 1석뿐이라 다른 DVD 는 같은 시간에 못 본다.
        assertCode("NO_SEAT", () -> service.reserveMedia("M002", 2, at(1, 15), 1));
        assertCode("INVALID_INPUT", () -> service.reserveMedia("M002", 2, at(1, 10), 3));
        assertEquals(3, service.media(null).size());
        assertEquals(1, service.media("블루").size());
    }

    // ---------- 취소·이용 종료 ----------

    @Test
    void futureReservationIsCanceledAndOngoingOneIsEnded() throws SQLException {
        Reservation future = service.reserveMedia("M001", 1, at(1, 15), 1);
        Reservation seat = service.reserveSeat("M001", 1, 3, at(0, 10), 3);

        assertEquals("CANCELED", service.cancel("MEDIA", future.id(), "M001").action());
        assertEquals(0, count("SELECT COUNT(*) FROM mediaseatreservation"));

        ReservationService.CancelResult ended = service.cancel("seat", seat.id(), "M001");
        assertEquals("ENDED", ended.action());
        assertEquals(TODAY.atTime(10, 30), ended.reservation().end());
        assertEquals(10, service.rooms().get(0).availableSeats());
        assertCode("ALREADY_ENDED", () -> service.cancel("SEAT", seat.id(), "M001"));
    }

    @Test
    void membersCanCancelOnlyTheirOwnButStaffCanCancelAny() {
        Reservation r = service.reserveTeamRoom("M001", 1, at(2, 10), 1, 2);

        assertCode("NOT_MINE", () -> service.cancel("TEAMROOM", r.id(), "M002"));
        assertCode("RESERVATION_NOT_FOUND", () -> service.cancel("TEAMROOM", 999, null));
        assertCode("INVALID_INPUT", () -> service.cancel("ROOM", r.id(), null));
        assertEquals("CANCELED", service.cancel("TEAMROOM", r.id(), null).action());
    }

    @Test
    void listsMyReservationsAndAllOnADate() {
        service.reserveSeat("M001", 1, 1, at(1, 9), 2);
        service.reserveTeamRoom("M001", 1, at(1, 14), 1, 2);
        service.reserveMedia("M002", 1, at(1, 10), 1);

        List<Reservation> mine = service.mine("M001");
        assertEquals(2, mine.size());
        assertEquals(ReservationKind.SEAT, mine.get(0).kind());
        assertEquals("홍길동", mine.get(0).memberName());

        List<Reservation> day = service.onDate(TODAY.plusDays(1));
        assertEquals(List.of(ReservationKind.SEAT, ReservationKind.MEDIA, ReservationKind.TEAMROOM),
                day.stream().map(Reservation::kind).toList());
    }

    @Test
    void sameTimeSeatsAreListedByRoomThenSeatNumber() {
        service.reserveSeat("M001", 1, 10, at(1, 10), 1);   // 좌석 번호: 10번보다 2번이 먼저
        service.reserveSeat("M002", 1, 2, at(1, 10), 1);
        service.reserveSeat("M001", 2, 1, at(1, 12), 1);    // 열람실: 2보다 1이 먼저
        service.reserveSeat("M002", 1, 3, at(1, 12), 1);

        assertEquals(List.of("시험열람실1 2번", "시험열람실1 10번", "시험열람실1 3번", "시험열람실2 1번"),
                service.onDate(TODAY.plusDays(1)).stream().map(Reservation::place).toList());
    }

    private int count(String sql) throws SQLException {
        try (Connection c = db.open(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static ServiceException assertCode(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
        assertTrue(e.getMessage() != null && !e.getMessage().isBlank());
        return e;
    }
}
