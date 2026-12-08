package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import library.TestDatabase;
import library.db.Database;
import library.model.EventApplicant;
import library.service.EventService.EventForm;
import library.service.EventService.EventTypeForm;
import library.service.EventService.EventView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** 오늘 = 2030-01-07. fixture: 유형 1 시험강연(기한 없음), 2 시험교실(2030-01-31까지), 회원 M001·M002. */
class EventServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2030, 1, 7);

    private Database db;
    private EventService events;

    @BeforeEach
    void setUp() {
        db = TestDatabase.fresh();
        events = new EventService(db, Clock.fixed(TODAY.atTime(10, 30).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }

    private static LocalDate day(int plus) {
        return TODAY.plusDays(plus);
    }

    private EventView create(String name, int date, Integer deadline, Integer capacity) {
        return events.createEvent(new EventForm(null, name, 1, day(date), "19:00", "강당",
                deadline == null ? null : day(deadline), capacity));
    }

    private static void assertRule(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
    }

    private EventView find(List<EventView> list, int id) {
        return list.stream().filter(e -> e.eventId() == id).findFirst().orElseThrow();
    }

    // ---------- 상태 ----------

    @Test
    void statusFollowsDatesAndCapacity() {
        EventView open = create("접수 중", 5, 3, 10);
        EventView noDeadline = create("마감일 없음", 4, null, null);
        EventView closed = create("접수 마감", 5, -1, 10);
        EventView ended = create("종료", -2, -3, 10);
        EventView full = create("정원 마감", 5, null, 1);
        events.apply("M001", full.eventId());

        List<EventView> upcoming = events.upcoming();

        assertEquals("OPEN", open.status());
        assertEquals(day(3), open.lastApplyDate());
        assertEquals("OPEN", noDeadline.status());
        assertEquals(day(4), noDeadline.lastApplyDate());
        assertEquals("CLOSED", closed.status());
        assertEquals("ENDED", ended.status());
        assertEquals("FULL", find(upcoming, full.eventId()).status());
        assertEquals("정원 마감", find(upcoming, full.eventId()).statusLabel());
        assertEquals(List.of("마감일 없음", "접수 중", "접수 마감", "정원 마감"),
                upcoming.stream().map(EventView::name).toList());
        assertEquals("시험강연", open.typeName());
        assertEquals("누구나", open.condition());
        assertEquals("19:00", open.startTime());
    }

    // ---------- 신청·취소 ----------

    @Test
    void memberAppliesOnceAndCapacityIsKept() {
        EventView e = create("강연", 5, 3, 1);

        EventView applied = events.apply("M001", e.eventId());

        assertEquals(1, applied.applied());
        assertEquals("FULL", applied.status());
        assertRule("ALREADY_APPLIED", () -> events.apply("M001", e.eventId()));
        assertRule("FULL", () -> events.apply("M002", e.eventId()));
        assertRule("EVENT_NOT_FOUND", () -> events.apply("M001", 99));
    }

    @Test
    void applyingOutsideRegistrationIsRefused() {
        EventView closed = create("접수 마감", 5, -1, 10);
        EventView ended = create("종료", -2, -3, 10);

        assertRule("NOT_OPEN", () -> events.apply("M001", closed.eventId()));
        assertRule("NOT_OPEN", () -> events.apply("M001", ended.eventId()));
    }

    @Test
    void memberCancelsUntilTheDayBefore() {
        EventView tomorrow = create("내일", 1, null, 10);
        EventView today = create("오늘", 0, null, 10);
        events.apply("M001", tomorrow.eventId());
        events.apply("M001", today.eventId());

        events.cancel("M001", tomorrow.eventId());

        assertEquals(List.of("오늘"), events.mine("M001").stream().map(m -> m.event().name()).toList());
        assertRule("TOO_LATE", () -> events.cancel("M001", today.eventId()));
        assertRule("NOT_APPLIED", () -> events.cancel("M002", today.eventId()));
    }

    @Test
    void staffCancelsAnyTimeAndSeesApplicants() {
        EventView today = create("오늘", 0, null, 10);
        events.apply("M001", today.eventId());
        events.apply("M002", today.eventId());

        assertEquals(List.of("홍길동", "김영희"),
                events.applicants(today.eventId()).stream().map(EventApplicant::memberName).toList());
        events.staffCancel(today.eventId(), "M001");

        assertEquals(List.of("M002"),
                events.applicants(today.eventId()).stream().map(EventApplicant::memberId).toList());
    }

    @Test
    void myApplicationsIncludePastEventsNewestFirst() {
        EventView soon = create("곧", 2, null, 10);
        EventView later = create("나중", 9, null, 10);
        events.apply("M001", soon.eventId());
        events.apply("M001", later.eventId());

        var mine = events.mine("M001");

        assertEquals(List.of("나중", "곧"), mine.stream().map(m -> m.event().name()).toList());
        assertEquals(TODAY.atTime(10, 30), mine.get(0).appliedAt());
    }

    // ---------- 직원 등록·수정·삭제 ----------

    @Test
    void eventFormIsChecked() {
        assertRule("INVALID_INPUT", () -> create("마감이 행사 뒤", 3, 4, 10));
        assertRule("INVALID_INPUT", () -> create(" ", 3, null, 10));
        assertRule("INVALID_INPUT", () -> create("정원 0", 3, null, 0));
        assertRule("INVALID_INPUT", () -> events.createEvent(new EventForm(null, "날짜 없음", 1, null, null, null, null, null)));
        assertRule("INVALID_INPUT", () -> events.createEvent(new EventForm(null, "시각", 1, day(3), "7pm", null, null, null)));
        assertRule("TYPE_NOT_FOUND", () -> events.createEvent(new EventForm(null, "유형", 9, day(3), null, null, null, null)));
        assertRule("TYPE_EXPIRED", () -> events.createEvent(new EventForm(null, "기한 뒤", 2,
                LocalDate.of(2030, 2, 1), null, null, null, null)));
        assertEquals("시험교실", events.createEvent(new EventForm(null, "기한 안", 2,
                LocalDate.of(2030, 1, 31), null, null, null, null)).typeName());
    }

    @Test
    void capacityCannotDropBelowApplicants() {
        EventView e = create("강연", 5, null, 3);
        events.apply("M001", e.eventId());
        events.apply("M002", e.eventId());

        assertRule("CAPACITY_BELOW_APPLIED", () -> events.updateEvent(
                new EventForm(e.eventId(), "강연", 1, day(5), "19:00", "강당", null, 1)));
        EventView edited = events.updateEvent(new EventForm(e.eventId(), "강연(변경)", 1, day(6), "18:30", "세미나실", day(4), 2));

        assertEquals("강연(변경)", edited.name());
        assertEquals("18:30", edited.startTime());
        assertEquals("FULL", edited.status());
    }

    @Test
    void eventWithApplicantsCannotBeDeleted() {
        EventView e = create("강연", 5, null, 3);
        events.apply("M001", e.eventId());

        assertRule("HAS_APPLICANTS", () -> events.deleteEvent(e.eventId()));
        events.staffCancel(e.eventId(), "M001");
        events.deleteEvent(e.eventId());

        assertTrue(events.admin().events().isEmpty());
        assertRule("EVENT_NOT_FOUND", () -> events.deleteEvent(e.eventId()));
    }

    @Test
    void typeHoldingPeriodCannotCutOffExistingEvents() {
        events.createEvent(new EventForm(null, "3월 강연", 1, LocalDate.of(2030, 3, 1), null, null, null, null));

        assertRule("TYPE_EXPIRED", () -> events.updateType(new EventTypeForm(1, "시험강연", "누구나", LocalDate.of(2030, 2, 1))));
        assertEquals(LocalDate.of(2030, 3, 31),
                events.updateType(new EventTypeForm(1, "시험강연", "성인", LocalDate.of(2030, 3, 31))).holdingUntil());

        var created = events.createType(new EventTypeForm(null, " 북클럽 ", null, null));
        assertEquals(3, created.eventTypeId());
        assertEquals("북클럽", created.name());
        assertRule("INVALID_INPUT", () -> events.createType(new EventTypeForm(null, "", null, null)));
    }

    @Test
    void triggerRefusesAnInsertOverCapacity() throws SQLException {
        EventView e = create("강연", 5, null, 1);
        events.apply("M001", e.eventId());

        try (Connection c = db.open(); Statement st = c.createStatement()) {
            SQLException error = assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO eventapplications (EventID, MemberID, AppliedAt) VALUES (" + e.eventId() + ", 'M002', NOW())"));
            assertTrue(error.getMessage().contains("정원"), error.getMessage());
        }
    }
}
