package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import library.TestDatabase;
import library.db.Database;
import library.model.Facility;
import library.model.MediaInfo;
import library.model.MediaSeat;
import library.model.TeamRoomInfo;
import library.service.FacilityService.FacilityForm;
import library.service.FacilityService.MediaForm;
import library.service.FacilityService.MediaSeatForm;
import library.service.FacilityService.TeamRoomForm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * 지금 = 2030-01-07(월) 10:30. fixture: 시설 1·2 = 열람실(10석, 4석, 담당 9001 직원일), 팀룸 A(6)·B(4)·C(예약 불가),
 * 미디어 1·2 DVD, 3 블루레이, 감상 좌석 1 DVD, 2 블루레이. 직원 9001, 9002.
 */
class FacilityServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2030, 1, 7);

    private Database db;
    private Clock clock;
    private FacilityService facilities;
    private ReservationService reservations;

    @BeforeEach
    void setUp() {
        db = TestDatabase.fresh();
        clock = Clock.fixed(TODAY.atTime(10, 30).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        facilities = new FacilityService(db, clock);
        reservations = new ReservationService(db, clock);
    }

    private static LocalDateTime at(int plusDays, int hour) {
        return TODAY.plusDays(plusDays).atTime(hour, 0);
    }

    private static void assertRule(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
    }

    private Facility facility(int id) {
        return facilities.overview().facilities().stream().filter(f -> f.facilityId() == id).findFirst().orElseThrow();
    }

    // ---------- 시설·열람실 ----------

    @Test
    void overviewShowsManagerNameAndSeats() {
        Facility f = facility(1);

        assertEquals("시험열람실1", f.name());
        assertEquals(9001, f.managerId());
        assertEquals("직원일", f.managerName());
        assertEquals(10, f.totalSeats());
        assertEquals(10, f.availableSeats());
        assertEquals(3, facilities.overview().employees().size());
    }

    @Test
    void newReadingRoomGetsNextIdAndAllSeatsFree() {
        Facility f = facilities.createFacility(new FacilityForm(null, " 제3열람실 ", "4층", 9002, 6));

        assertEquals(3, f.facilityId());
        assertEquals("제3열람실", f.name());
        assertEquals("직원이", f.managerName());
        assertEquals(6, f.availableSeats());
        assertTrue(reservations.rooms().stream().anyMatch(r -> r.facilityId() == 3 && r.totalSeats() == 6));
    }

    @Test
    void facilityWithoutSeatsIsNotAReadingRoom() {
        Facility f = facilities.createFacility(new FacilityForm(null, "강당", "지하 1층", null, null));

        assertNull(f.totalSeats());
        assertNull(f.managerId());
        assertFalse(reservations.rooms().stream().anyMatch(r -> r.facilityId() == f.facilityId()));
    }

    @Test
    void addingSeatsLaterMakesAFacilityAReadingRoom() {
        Facility hall = facilities.createFacility(new FacilityForm(null, "강당", null, null, null));

        Facility f = facilities.updateFacility(new FacilityForm(hall.facilityId(), "강당", null, null, 20));

        assertEquals(20, f.totalSeats());
        assertTrue(reservations.rooms().stream().anyMatch(r -> r.facilityId() == hall.facilityId()));
    }

    @Test
    void managerMustBeAnEmployeeAndNameIsRequired() {
        assertRule("MANAGER_NOT_FOUND", () -> facilities.createFacility(new FacilityForm(null, "강당", null, 7777, null)));
        assertRule("INVALID_INPUT", () -> facilities.createFacility(new FacilityForm(null, " ", null, null, null)));
        assertRule("INVALID_INPUT", () -> facilities.createFacility(new FacilityForm(null, "열람실", null, null, 0)));
        assertRule("INVALID_INPUT", () -> facilities.updateFacility(new FacilityForm(1, "시험열람실1", null, 9001, null)));
        assertRule("FACILITY_NOT_FOUND", () -> facilities.updateFacility(new FacilityForm(99, "없음", null, null, null)));
    }

    @Test
    void seatsCannotShrinkBelowARemainingReservation() {
        reservations.reserveSeat("M001", 1, 9, at(1, 10), 2);

        assertRule("SEATS_RESERVED", () -> facilities.updateFacility(new FacilityForm(1, "시험열람실1", "2층", 9001, 8)));
        assertEquals(9, facilities.updateFacility(new FacilityForm(1, "시험열람실1", "2층", 9001, 9)).totalSeats());
    }

    @Test
    void changingSeatCountKeepsSeatsInUse() {
        reservations.reserveSeat("M001", 1, 3, at(0, 10), 2);

        Facility f = facilities.updateFacility(new FacilityForm(1, "제1열람실", "2층", 9002, 12));

        assertEquals("제1열람실", f.name());
        assertEquals(12, f.totalSeats());
        assertEquals(11, f.availableSeats());
        assertEquals(1, f.remaining());
    }

    @Test
    void reservingASeatBeyondTheNewCountIsRefused() {
        facilities.updateFacility(new FacilityForm(2, "시험열람실2", "3층", 9001, 2));

        assertRule("INVALID_INPUT", () -> reservations.reserveSeat("M001", 2, 3, at(1, 10), 1));
    }

    // ---------- 팀룸 ----------

    @Test
    void teamRoomIsCreatedAndEdited() {
        TeamRoomInfo t = facilities.createTeamRoom(new TeamRoomForm(null, "팀룸 D", 5, true));
        assertEquals(4, t.teamRoomId());

        TeamRoomInfo edited = facilities.updateTeamRoom(new TeamRoomForm(4, "팀룸 D(창가)", 6, false));

        assertEquals("팀룸 D(창가)", edited.name());
        assertEquals(6, edited.capacity());
        assertFalse(edited.open());
        assertRule("INVALID_INPUT", () -> facilities.createTeamRoom(new TeamRoomForm(null, "1인실", 1, true)));
        assertRule("INVALID_INPUT", () -> facilities.createTeamRoom(new TeamRoomForm(null, "팀룸 E", null, true)));
    }

    @Test
    void capacityCannotDropBelowAReservedHeadcount() {
        reservations.reserveTeamRoom("M001", 1, at(1, 14), 2, 5);

        assertRule("CAPACITY_RESERVED", () -> facilities.updateTeamRoom(new TeamRoomForm(1, "시험팀룸A", 4, true)));
        assertEquals(5, facilities.updateTeamRoom(new TeamRoomForm(1, "시험팀룸A", 5, true)).capacity());
    }

    @Test
    void closingATeamRoomKeepsItsReservationsButBlocksNewOnes() {
        reservations.reserveTeamRoom("M001", 1, at(1, 14), 2, 3);

        TeamRoomInfo closed = facilities.updateTeamRoom(new TeamRoomForm(1, "시험팀룸A", 6, false));

        assertEquals(1, closed.remaining());
        assertEquals(1, reservations.mine("M001").size());
        assertRule("ROOM_CLOSED", () -> reservations.reserveTeamRoom("M002", 1, at(2, 14), 2, 3));
    }

    // ---------- 미디어 ----------

    @Test
    void newMediaIsRegisteredTodayAndCountsMatchingSeats() {
        MediaInfo m = facilities.createMedia(new MediaForm(null, "DVD", " 시험영화4 ", "감독4", "A-4"));

        assertEquals(4, m.mediaId());
        assertEquals("시험영화4", m.title());
        assertEquals(TODAY, m.registrationDate());
        assertEquals(1, m.seats());
        assertRule("INVALID_INPUT", () -> facilities.createMedia(new MediaForm(null, "DVD", "", null, null)));
        assertRule("INVALID_INPUT", () -> facilities.createMedia(new MediaForm(null, " ", "제목", null, null)));
    }

    @Test
    void mediaTypeIsLockedWhileReservedButTitleIsNot() {
        reservations.reserveMedia("M001", 1, at(1, 15), 2);

        assertRule("MEDIA_RESERVED", () -> facilities.updateMedia(new MediaForm(1, "블루레이", "시험영화1", "감독1", "A-1")));
        MediaInfo m = facilities.updateMedia(new MediaForm(1, "DVD", "시험영화1(감독판)", "감독1", "A-9"));
        assertEquals("시험영화1(감독판)", m.title());
        assertEquals(LocalDate.of(2025, 1, 1), m.registrationDate());
        assertEquals(1, m.remaining());
    }

    @Test
    void aNewSeatTypeMakesANewMediaTypeReservable() {
        MediaInfo book = facilities.createMedia(new MediaForm(null, "오디오북", "시험낭독", "낭독자", "C-1"));
        assertEquals(0, book.seats());
        assertRule("NO_SEAT", () -> reservations.reserveMedia("M001", book.mediaId(), at(1, 10), 1));

        MediaSeat seat = facilities.createMediaSeat(new MediaSeatForm(null, "안쪽", "오디오북"));

        assertEquals(3, seat.seatNumber());
        assertEquals("좌석 3번", reservations.reserveMedia("M001", book.mediaId(), at(1, 10), 1).detail());
        assertTrue(facilities.overview().mediaTypes().contains("오디오북"));
    }

    @Test
    void seatTypeIsLockedWhileReserved() {
        reservations.reserveMedia("M001", 1, at(1, 15), 2);

        assertRule("SEAT_RESERVED", () -> facilities.updateMediaSeat(new MediaSeatForm(1, "창가", "블루레이")));
        MediaSeat moved = facilities.updateMediaSeat(new MediaSeatForm(1, "창가 끝", "DVD"));
        assertEquals("창가 끝", moved.location());
        assertEquals(1, moved.remaining());
        assertEquals("블루레이", facilities.updateMediaSeat(new MediaSeatForm(2, "중앙", "블루레이")).type());
        assertRule("MEDIA_SEAT_NOT_FOUND", () -> facilities.updateMediaSeat(new MediaSeatForm(9, "어딘가", "DVD")));
    }

    @Test
    void endedReservationsDoNotBlockChanges() {
        Clock earlier = Clock.fixed(TODAY.atTime(9, 10).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        new ReservationService(db, earlier).reserveSeat("M001", 1, 9, at(0, 9), 1);

        assertEquals(5, facilities.updateFacility(new FacilityForm(1, "시험열람실1", "2층", 9001, 5)).totalSeats());
    }
}
