package library.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import library.dao.EventDao;
import library.db.Database;
import library.model.Event;
import library.model.EventApplicant;
import library.model.EventType;
import library.service.ServiceException.Kind;

/**
 * 행사: 회원의 조회·신청·취소, 직원의 유형·행사 등록·수정·삭제와 신청자 관리.
 * 신청 마감일 = 접수 마감일(RegistrationPeriod), 없으면 행사 날짜. 정원은 행사 행을 잠근 뒤 검사한다
 * (DB 트리거 trg_eventapplications_before_insert 도 막는다).
 */
public final class EventService {
    public static final int MAX_CAPACITY = 500;

    /** 행사 상태. */
    public enum Status {
        OPEN("접수 중"), FULL("정원 마감"), CLOSED("접수 마감"), ENDED("종료");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** 화면에 보내는 행사. startTime 은 "19:00" 꼴, 없으면 null. */
    public record EventView(int eventId, String name, Integer typeId, String typeName, String condition,
                            LocalDate date, String startTime, String location, LocalDate deadline,
                            LocalDate lastApplyDate, Integer capacity, int applied, String status,
                            String statusLabel) {
    }

    /** 내 신청. */
    public record MyApplication(EventView event, LocalDateTime appliedAt) {
    }

    /** 직원 화면이 한 번에 받는 목록. */
    public record Admin(List<EventType> types, List<EventView> events) {
    }

    /** 행사 등록·수정 입력. 등록할 때 eventId 는 무시한다. startTime 은 "19:00" 꼴. */
    public record EventForm(Integer eventId, String name, Integer typeId, LocalDate date, String startTime,
                            String location, LocalDate deadline, Integer capacity) {
    }

    public record EventTypeForm(Integer eventTypeId, String name, String condition, LocalDate holdingUntil) {
    }

    /** 검사를 마친 행사 입력. */
    private record CheckedEvent(String name, int typeId, LocalDate date, LocalTime start, String location,
                                LocalDate deadline, Integer capacity) {
    }

    private final EventDao dao;
    private final Clock clock;

    public EventService(Database db, Clock clock) {
        this.dao = new EventDao(db);
        this.clock = clock;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }

    private LocalDate today() {
        return now().toLocalDate();
    }

    // ---------- 회원 ----------

    /** 끝나지 않은 행사(오늘 포함), 날짜·시각 순. */
    public List<EventView> upcoming() {
        LocalDate today = today();
        return dao.upcoming(today).stream().map(e -> view(e, today)).toList();
    }

    /** 내 신청, 행사 날짜가 늦은 것부터 (지난 행사 포함). */
    public List<MyApplication> mine(String memberId) {
        LocalDate today = today();
        return dao.applications(memberId).stream()
                .map(a -> new MyApplication(view(a.event(), today), a.appliedAt())).toList();
    }

    public EventView apply(String memberId, Integer rawEventId) {
        int id = Input.id(rawEventId, "행사");
        LocalDateTime now = now();
        dao.transaction(c -> {
            Event e = dao.lockEvent(c, id).orElseThrow(EventService::eventNotFound);
            Status status = status(e, now.toLocalDate());
            if (status == Status.ENDED || status == Status.CLOSED) {
                throw rule("NOT_OPEN", "접수 기간이 아닙니다.");
            }
            if (dao.hasApplied(c, id, memberId)) {
                throw rule("ALREADY_APPLIED", "이미 신청한 행사입니다.");
            }
            if (status == Status.FULL) {
                throw rule("FULL", "정원이 찼습니다.");
            }
            dao.insertApplication(c, id, memberId, now);
            return null;
        });
        return event(id);
    }

    /** 회원 본인의 취소. 행사 전날까지. */
    public void cancel(String memberId, Integer rawEventId) {
        int id = Input.id(rawEventId, "행사");
        LocalDate today = today();
        dao.transaction(c -> {
            Event e = dao.lockEvent(c, id).orElseThrow(EventService::eventNotFound);
            if (!dao.hasApplied(c, id, memberId)) {
                throw notApplied();
            }
            if (e.date() != null && !today.isBefore(e.date())) {
                throw rule("TOO_LATE", "행사 전날까지 취소할 수 있습니다. 안내데스크에 문의해 주세요.");
            }
            dao.deleteApplication(c, id, memberId);
            return null;
        });
    }

    // ---------- 직원 ----------

    public Admin admin() {
        LocalDate today = today();
        return new Admin(dao.types(), dao.all().stream().map(e -> view(e, today)).toList());
    }

    public List<EventApplicant> applicants(Integer rawEventId) {
        int id = Input.id(rawEventId, "행사");
        event(id);
        return dao.applicants(id);
    }

    /** 직원의 신청 취소. 날짜 제한 없음. */
    public void staffCancel(Integer rawEventId, String memberId) {
        int id = Input.id(rawEventId, "행사");
        dao.transaction(c -> {
            dao.lockEvent(c, id).orElseThrow(EventService::eventNotFound);
            if (dao.deleteApplication(c, id, memberId == null ? "" : memberId.strip()) == 0) {
                throw notApplied();
            }
            return null;
        });
    }

    public EventView createEvent(EventForm f) {
        CheckedEvent v = check(f);
        int id = dao.transaction(c -> {
            checkType(dao.lockType(c, v.typeId()).orElseThrow(EventService::typeNotFound), v.date());
            return dao.insertEvent(c, v.name(), v.typeId(), v.date(), v.start(), v.location(), v.deadline(),
                    v.capacity());
        });
        return event(id);
    }

    public EventView updateEvent(EventForm f) {
        int id = Input.id(f.eventId(), "행사");
        CheckedEvent v = check(f);
        dao.transaction(c -> {
            Event e = dao.lockEvent(c, id).orElseThrow(EventService::eventNotFound);
            checkType(dao.lockType(c, v.typeId()).orElseThrow(EventService::typeNotFound), v.date());
            if (v.capacity() != null && e.applied() > v.capacity()) {
                throw rule("CAPACITY_BELOW_APPLIED", "신청자(" + e.applied() + "명)보다 정원을 적게 할 수 없습니다.");
            }
            dao.updateEvent(c, id, v.name(), v.typeId(), v.date(), v.start(), v.location(), v.deadline(),
                    v.capacity());
            return null;
        });
        return event(id);
    }

    /** 신청자가 없을 때만 삭제한다. */
    public void deleteEvent(Integer rawEventId) {
        int id = Input.id(rawEventId, "행사");
        dao.transaction(c -> {
            Event e = dao.lockEvent(c, id).orElseThrow(EventService::eventNotFound);
            if (e.applied() > 0) {
                throw rule("HAS_APPLICANTS", "신청자가 " + e.applied() + "명 있어 삭제할 수 없습니다. 신청을 먼저 취소해 주세요.");
            }
            dao.deleteEvent(c, id);
            return null;
        });
    }

    public EventType createType(EventTypeForm f) {
        String name = Input.required(f.name(), "유형 이름");
        String condition = Input.optional(f.condition(), "참가 조건");
        int id = dao.transaction(c -> dao.insertType(c, name, condition, f.holdingUntil()));
        return type(id);
    }

    /** 운영 기한을 앞당겨 이미 있는 행사가 기한 뒤가 되면 거부한다. */
    public EventType updateType(EventTypeForm f) {
        int id = Input.id(f.eventTypeId(), "유형");
        String name = Input.required(f.name(), "유형 이름");
        String condition = Input.optional(f.condition(), "참가 조건");
        dao.transaction(c -> {
            dao.lockType(c, id).orElseThrow(EventService::typeNotFound);
            LocalDate last = dao.lastEventDate(c, id);
            if (f.holdingUntil() != null && last != null && last.isAfter(f.holdingUntil())) {
                throw rule("TYPE_EXPIRED", "이 유형의 행사(" + last + ")가 운영 기한 뒤에 있습니다.");
            }
            dao.updateType(c, id, name, condition, f.holdingUntil());
            return null;
        });
        return type(id);
    }

    // ---------- 상태·변환 ----------

    /** 신청 마감일: 접수 마감일, 없으면 행사 날짜. */
    private static LocalDate lastApplyDate(Event e) {
        return e.deadline() != null ? e.deadline() : e.date();
    }

    static Status status(Event e, LocalDate today) {
        if (e.date() != null && e.date().isBefore(today)) {
            return Status.ENDED;
        }
        LocalDate last = lastApplyDate(e);
        if (last == null || today.isAfter(last)) {
            return Status.CLOSED;
        }
        if (e.capacity() != null && e.applied() >= e.capacity()) {
            return Status.FULL;
        }
        return Status.OPEN;
    }

    private static EventView view(Event e, LocalDate today) {
        Status s = status(e, today);
        String start = e.startTime() == null ? null : e.startTime().toString().substring(0, 5);
        return new EventView(e.eventId(), e.name(), e.typeId(), e.typeName(), e.condition(), e.date(), start,
                e.location(), e.deadline(), lastApplyDate(e), e.capacity(), e.applied(), s.name(), s.label());
    }

    private EventView event(int id) {
        return dao.event(id).map(e -> view(e, today())).orElseThrow(EventService::eventNotFound);
    }

    private EventType type(int id) {
        return dao.type(id).orElseThrow(EventService::typeNotFound);
    }

    // ---------- 입력 검사 ----------

    private static CheckedEvent check(EventForm f) {
        String name = Input.required(f.name(), "행사 이름");
        if (f.typeId() == null) {
            throw ServiceException.invalid("유형을 선택해 주세요.");
        }
        if (f.date() == null) {
            throw ServiceException.invalid("행사 날짜를 입력해 주세요.");
        }
        LocalTime start = null;
        if (f.startTime() != null && !f.startTime().isBlank()) {
            try {
                start = LocalTime.parse(f.startTime().strip());
            } catch (DateTimeParseException e) {
                throw ServiceException.invalid("시작 시각은 19:00처럼 입력해 주세요.");
            }
        }
        if (f.deadline() != null && f.deadline().isAfter(f.date())) {
            throw ServiceException.invalid("접수 마감일은 행사 날짜 이전이어야 합니다.");
        }
        if (f.capacity() != null && (f.capacity() < 1 || f.capacity() > MAX_CAPACITY)) {
            throw ServiceException.invalid("정원은 1~" + MAX_CAPACITY + "명입니다. 제한이 없으면 비워 두세요.");
        }
        return new CheckedEvent(name, f.typeId(), f.date(), start, Input.optional(f.location(), "장소"),
                f.deadline(), f.capacity());
    }

    private static void checkType(EventType t, LocalDate date) {
        if (t.holdingUntil() != null && date.isAfter(t.holdingUntil())) {
            throw rule("TYPE_EXPIRED", "'" + t.name() + "' 유형은 " + t.holdingUntil() + "까지 운영합니다.");
        }
    }

    private static ServiceException rule(String code, String message) {
        return new ServiceException(Kind.RULE_VIOLATION, code, message);
    }

    private static ServiceException eventNotFound() {
        return new ServiceException(Kind.NOT_FOUND, "EVENT_NOT_FOUND", "없는 행사입니다.");
    }

    private static ServiceException typeNotFound() {
        return new ServiceException(Kind.INVALID_INPUT, "TYPE_NOT_FOUND", "없는 행사 유형입니다.");
    }

    private static ServiceException notApplied() {
        return new ServiceException(Kind.NOT_FOUND, "NOT_APPLIED", "신청 내역이 없습니다.");
    }
}
