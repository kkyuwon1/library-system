package library.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import library.dao.ReservationDao;
import library.db.Database;
import library.model.Media;
import library.model.ReadingRoom;
import library.model.Reservation;
import library.model.ReservationKind;
import library.model.TeamRoom;
import library.model.TimeSlot;
import library.service.ServiceException.Kind;

/**
 * 시설 예약: 열람실 좌석, 팀룸, 미디어(자료 + 감상 좌석 자동 배정).
 * 규칙은 ReservationKind 에 있고, 겹침 검사는 대상 행을 잠근 트랜잭션 안에서 한다.
 * 지금 시각은 Clock 으로 받는다 (테스트에서 고정).
 */
public final class ReservationService {
    /** 내 예약에 보여 줄 끝난 예약의 기간. */
    private static final int RECENT_DAYS = 7;

    /** 팀룸 하루 일정과 그날 예약된 시간대. */
    public record TeamRoomDay(LocalDate date, List<TeamRoom> rooms, List<TimeSlot> slots) {
    }

    /** 취소 결과. action: CANCELED(시작 전 취소) 또는 ENDED(이용 종료). */
    public record CancelResult(String action, Reservation reservation) {
    }

    private final ReservationDao dao;
    private final Clock clock;

    public ReservationService(Database db, Clock clock) {
        this.dao = new ReservationDao(db);
        this.clock = clock;
    }

    /** 지금 시각 (분 단위). */
    public LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MINUTES);
    }

    // ---------- 조회 ----------

    /** 열람실과 지금 빈 좌석 수. 조회하기 전에 이용 현황을 갱신한다. */
    public List<ReadingRoom> rooms() {
        dao.refreshSeats(now());
        return dao.rooms();
    }

    /** 그 시간대에 예약된 좌석 번호. */
    public List<Integer> takenSeats(Integer facilityId, LocalDateTime start, Integer hours) {
        ReadingRoom room = room(facilityId);
        checkTime(ReservationKind.SEAT, start, hours);
        return dao.takenSeats(room.facilityId(), start, start.plusHours(hours));
    }

    public TeamRoomDay teamRooms(LocalDate date) {
        LocalDate day = date == null ? now().toLocalDate() : date;
        return new TeamRoomDay(day, dao.teamRooms(), dao.teamRoomSlots(day));
    }

    public List<Media> media(String q) {
        String keyword = q == null || q.isBlank() ? null : q.strip();
        return dao.media(keyword);
    }

    public List<TimeSlot> mediaSlots(Integer mediaId, LocalDate date) {
        Media m = mediaItem(mediaId);
        return dao.mediaSlots(m.mediaId(), date == null ? now().toLocalDate() : date);
    }

    /** 회원의 예약: 지금 이후 것과 최근 7일 안에 끝난 것. */
    public List<Reservation> mine(String memberId) {
        dao.refreshSeats(now());
        return dao.byMember(memberId, now().minusDays(RECENT_DAYS));
    }

    /** 그날 시작하는 모든 예약 (직원). */
    public List<Reservation> onDate(LocalDate date) {
        dao.refreshSeats(now());
        return dao.onDate(date == null ? now().toLocalDate() : date);
    }

    // ---------- 예약 ----------

    public Reservation reserveSeat(String memberId, Integer facilityId, Integer seat, LocalDateTime start,
                                   Integer hours) {
        ReadingRoom room = room(facilityId);
        checkTime(ReservationKind.SEAT, start, hours);
        if (seat == null || seat < 1 || seat > room.totalSeats()) {
            throw ServiceException.invalid("좌석 번호는 1~" + room.totalSeats() + "번입니다.");
        }
        LocalDateTime end = start.plusHours(hours);
        LocalDateTime now = now();
        int id = dao.transaction(c -> {
            dao.lockMember(c, memberId);
            if (seat > dao.lockRoom(c, room.facilityId())) {
                throw ServiceException.invalid("없는 좌석입니다. 좌석 수가 바뀌었으니 다시 골라 주세요.");
            }
            if (dao.seatOverlaps(c, room.facilityId(), seat, start, end)) {
                throw rule("SEAT_TAKEN", "이미 예약된 좌석입니다.");
            }
            if (dao.memberSeatOverlaps(c, memberId, start, end)) {
                throw rule("TIME_OVERLAP", "같은 시간에 다른 좌석 예약이 있습니다.");
            }
            int newId = dao.insertSeat(c, memberId, room.facilityId(), seat, start, end);
            dao.refreshSeats(c, now);
            return newId;
        });
        return find(ReservationKind.SEAT, id);
    }

    public Reservation reserveTeamRoom(String memberId, Integer teamRoomId, LocalDateTime start, Integer hours,
                                       Integer headcount) {
        TeamRoom room = teamRoom(teamRoomId);
        if (!room.open()) {
            throw rule("ROOM_CLOSED", "예약 불가 팀룸입니다.");
        }
        checkTime(ReservationKind.TEAMROOM, start, hours);
        if (headcount == null || headcount < 2 || headcount > room.capacity()) {
            throw ServiceException.invalid("인원은 2~" + room.capacity() + "명입니다.");
        }
        LocalDateTime end = start.plusHours(hours);
        LocalDate today = now().toLocalDate();
        int id = dao.transaction(c -> {
            dao.lockMember(c, memberId);
            TeamRoom current = dao.lockTeamRoom(c, room.teamRoomId()).orElse(room);
            if (!current.open()) {
                throw rule("ROOM_CLOSED", "예약 불가 팀룸입니다.");
            }
            if (headcount > current.capacity()) {
                throw ServiceException.invalid("인원은 2~" + current.capacity() + "명입니다.");
            }
            if (dao.teamRoomOverlaps(c, room.teamRoomId(), start, end)) {
                throw rule("ROOM_TAKEN", "이미 예약된 시간입니다.");
            }
            if (dao.memberHasTeamRoomOn(c, memberId, start.toLocalDate())) {
                throw rule("DAILY_LIMIT", "팀룸은 1인 1일 1건입니다.");
            }
            return dao.insertTeamRoom(c, memberId, room.teamRoomId(), today, start, end, headcount);
        });
        return find(ReservationKind.TEAMROOM, id);
    }

    /** 미디어 자료를 예약하고 같은 유형의 빈 감상 좌석을 자동 배정한다. */
    public Reservation reserveMedia(String memberId, Integer mediaId, LocalDateTime start, Integer hours) {
        Media m = mediaItem(mediaId);
        checkTime(ReservationKind.MEDIA, start, hours);
        LocalDateTime end = start.plusHours(hours);
        int id = dao.transaction(c -> {
            dao.lockMember(c, memberId);
            String type = dao.lockMedia(c, m.mediaId()).orElse(m.type());
            if (dao.mediaOverlaps(c, m.mediaId(), start, end)) {
                throw rule("MEDIA_TAKEN", "이미 예약된 자료입니다.");
            }
            if (dao.memberMediaOverlaps(c, memberId, start, end)) {
                throw rule("TIME_OVERLAP", "같은 시간에 다른 미디어 예약이 있습니다.");
            }
            dao.lockMediaSeats(c, type);
            Integer seat = dao.freeMediaSeat(c, type, start, end);
            if (seat == null) {
                throw rule("NO_SEAT", type + " 감상 좌석이 모두 찼습니다.");
            }
            return dao.insertMedia(c, memberId, m.mediaId(), seat, start, end);
        });
        return find(ReservationKind.MEDIA, id);
    }

    // ---------- 취소·이용 종료 ----------

    /**
     * 시작 전이면 취소(삭제), 이용 중이면 이용 종료(종료 시각을 지금으로).
     *
     * @param memberId 회원이 요청하면 그 회원ID, 직원이면 null (모든 예약 처리 가능)
     */
    public CancelResult cancel(String rawKind, Integer id, String memberId) {
        ReservationKind kind = kind(rawKind);
        if (id == null) {
            throw ServiceException.invalid("예약 번호가 없습니다.");
        }
        Reservation r = find(kind, id);
        if (memberId != null && !memberId.equals(r.memberId())) {
            throw new ServiceException(Kind.FORBIDDEN, "NOT_MINE", "본인 예약만 취소할 수 있습니다.");
        }
        LocalDateTime now = now();
        if (!r.end().isAfter(now)) {
            throw rule("ALREADY_ENDED", "이미 종료된 예약입니다.");
        }
        if (!now.isAfter(r.start())) {
            dao.transaction(c -> {
                dao.delete(c, kind, id);
                return null;
            });
            return new CancelResult("CANCELED", r);
        }
        dao.transaction(c -> {
            dao.endAt(c, kind, id, now);
            return null;
        });
        return new CancelResult("ENDED", find(kind, id));
    }

    // ---------- 검사 ----------

    /** 종류별 날짜·시간 규칙. 운영 09~22시, 정시 시작, 지난 시각 불가. */
    private void checkTime(ReservationKind kind, LocalDateTime start, Integer hours) {
        if (start == null) {
            throw ServiceException.invalid("시작 시각을 선택해 주세요.");
        }
        if (hours == null || hours < kind.minHours() || hours > kind.maxHours()) {
            throw ServiceException.invalid(kind.label() + " 이용 시간은 " + kind.minHours() + "~" + kind.maxHours()
                    + "시간입니다.");
        }
        if (start.getMinute() != 0 || start.getSecond() != 0 || start.getNano() != 0) {
            throw ServiceException.invalid("정시에만 시작할 수 있습니다.");
        }
        LocalDateTime now = now();
        LocalDate today = now.toLocalDate();
        LocalDate day = start.toLocalDate();
        if (day.isBefore(today) || day.isAfter(today.plusDays(kind.daysAhead()))) {
            throw rule("OUT_OF_RANGE", kind.label() + " 예약은 " + range(kind) + "만 가능합니다.");
        }
        if (start.getHour() < ReservationKind.OPEN_HOUR
                || start.plusHours(hours).isAfter(day.atTime(ReservationKind.CLOSE_HOUR, 0))) {
            throw ServiceException.invalid("운영 시간(" + ReservationKind.OPEN_HOUR + ":00~"
                    + ReservationKind.CLOSE_HOUR + ":00) 내에서 선택해 주세요.");
        }
        if (start.isBefore(now.truncatedTo(ChronoUnit.HOURS))) {
            throw rule("PAST_TIME", "이미 지난 시각입니다.");
        }
    }

    private static String range(ReservationKind kind) {
        return kind.daysAhead() == 1 ? "오늘·내일" : "오늘부터 " + (kind.daysAhead() + 1) + "일 이내";
    }

    private ReservationKind kind(String raw) {
        if (raw == null || raw.isBlank()) {
            throw ServiceException.invalid("예약 종류가 없습니다.");
        }
        try {
            return ReservationKind.valueOf(raw.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ServiceException.invalid("알 수 없는 예약 종류입니다: " + raw);
        }
    }

    private ReadingRoom room(Integer facilityId) {
        if (facilityId == null) {
            throw ServiceException.invalid("열람실을 선택해 주세요.");
        }
        return dao.room(facilityId).orElseThrow(() -> notFound("ROOM_NOT_FOUND", "없는 열람실입니다."));
    }

    private TeamRoom teamRoom(Integer id) {
        if (id == null) {
            throw ServiceException.invalid("팀룸을 선택해 주세요.");
        }
        return dao.teamRoom(id).orElseThrow(() -> notFound("TEAMROOM_NOT_FOUND", "없는 팀룸입니다."));
    }

    private Media mediaItem(Integer id) {
        if (id == null) {
            throw ServiceException.invalid("자료를 선택해 주세요.");
        }
        return dao.mediaItem(id).orElseThrow(() -> notFound("MEDIA_NOT_FOUND", "없는 미디어 자료입니다."));
    }

    private Reservation find(ReservationKind kind, int id) {
        return dao.find(kind, id).orElseThrow(() -> notFound("RESERVATION_NOT_FOUND", "없는 예약입니다."));
    }

    private static ServiceException rule(String code, String message) {
        return new ServiceException(Kind.RULE_VIOLATION, code, message);
    }

    private static ServiceException notFound(String code, String message) {
        return new ServiceException(Kind.NOT_FOUND, code, message);
    }
}
