package library.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import library.dao.EmployeeDao;
import library.dao.FacilityDao;
import library.dao.ReservationDao;
import library.db.Database;
import library.model.Employee;
import library.model.Facility;
import library.model.MediaInfo;
import library.model.MediaSeat;
import library.model.TeamRoom;
import library.model.TeamRoomInfo;
import library.service.ServiceException.Kind;

/**
 * 직원의 시설 등록·수정: 시설(열람실 좌석 수 포함), 팀룸, 미디어 자료, 감상 좌석. 삭제는 하지 않는다.
 * 남은 예약(끝나지 않은 예약)과 어긋나는 변경은 막는다. 대상 행을 잠근 뒤 검사하므로
 * 예약 서비스가 같은 행을 잠그고 넣는 예약과 엇갈리지 않는다.
 */
public final class FacilityService {
    public static final int MAX_SEATS = 300;
    public static final int MIN_CAPACITY = 2;
    public static final int MAX_CAPACITY = 30;

    /** 시설 등록·수정 입력. totalSeats 가 있으면 열람실. 등록할 때 facilityId 는 무시한다. */
    public record FacilityForm(Integer facilityId, String name, String location, Integer managerId,
                               Integer totalSeats) {
    }

    public record TeamRoomForm(Integer teamRoomId, String name, Integer capacity, Boolean open) {
    }

    public record MediaForm(Integer mediaId, String type, String title, String author, String location) {
    }

    public record MediaSeatForm(Integer seatNumber, String location, String type) {
    }

    /** 시설 관리 화면이 한 번에 받는 목록. */
    public record Overview(List<Facility> facilities, List<TeamRoomInfo> teamRooms, List<MediaInfo> media,
                           List<MediaSeat> mediaSeats, List<Employee> employees, List<String> mediaTypes) {
    }

    private final FacilityDao dao;
    private final ReservationDao reservations;
    private final EmployeeDao employees;
    private final Clock clock;

    public FacilityService(Database db, Clock clock) {
        this.dao = new FacilityDao(db);
        this.reservations = new ReservationDao(db);
        this.employees = new EmployeeDao(db);
        this.clock = clock;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MINUTES);
    }

    public Overview overview() {
        LocalDateTime now = now();
        reservations.refreshSeats(now);
        return new Overview(dao.facilities(now), dao.teamRooms(now), dao.media(now), dao.mediaSeats(now),
                employees.list(), dao.mediaTypes());
    }

    // ---------- 시설·열람실 ----------

    public Facility createFacility(FacilityForm f) {
        String name = Input.required(f.name(), "시설 이름");
        String location = Input.optional(f.location(), "위치");
        Integer manager = manager(f.managerId());
        Integer seats = f.totalSeats() == null ? null : seats(f.totalSeats());
        int id = reservations.transaction(c -> {
            int newId = dao.nextId(c, "libraryfacilities", "FacilityID");
            dao.insertFacility(c, newId, name, location, manager);
            if (seats != null) {
                dao.insertRoom(c, newId, seats);
            }
            return newId;
        });
        return facility(id);
    }

    public Facility updateFacility(FacilityForm f) {
        int id = Input.id(f.facilityId(), "시설");
        String name = Input.required(f.name(), "시설 이름");
        String location = Input.optional(f.location(), "위치");
        Integer manager = manager(f.managerId());
        Integer seats = f.totalSeats() == null ? null : seats(f.totalSeats());
        LocalDateTime now = now();
        reservations.transaction(c -> {
            if (!dao.lockFacility(c, id)) {
                throw notFound("FACILITY_NOT_FOUND", "없는 시설입니다.");
            }
            boolean readingRoom = reservations.lockRoom(c, id) > 0;
            if (readingRoom && seats == null) {
                throw ServiceException.invalid("열람실은 좌석 수를 입력해 주세요.");
            }
            if (readingRoom) {
                int over = dao.seatReservationsAbove(c, id, seats, now);
                if (over > 0) {
                    throw rule("SEATS_RESERVED", (seats + 1) + "번 이후 좌석에 남은 예약이 " + over
                            + "건 있어 좌석을 줄일 수 없습니다.");
                }
            }
            dao.updateFacility(c, id, name, location, manager);
            if (readingRoom) {
                reservations.refreshSeats(c, now);
                dao.setRoomSeats(c, id, seats);
            } else if (seats != null) {
                dao.insertRoom(c, id, seats);
            }
            return null;
        });
        return facility(id);
    }

    // ---------- 팀룸 ----------

    public TeamRoomInfo createTeamRoom(TeamRoomForm t) {
        String name = Input.required(t.name(), "팀룸 이름");
        int capacity = capacity(t.capacity());
        boolean open = t.open() == null || t.open();
        int id = reservations.transaction(c -> {
            int newId = dao.nextId(c, "teamroom", "TeamRoomID");
            dao.insertTeamRoom(c, newId, name, capacity, open);
            return newId;
        });
        return teamRoom(id);
    }

    /** 예약 불가로 바꿔도 남은 예약은 그대로 둔다. 새 예약만 막힌다. */
    public TeamRoomInfo updateTeamRoom(TeamRoomForm t) {
        int id = Input.id(t.teamRoomId(), "팀룸");
        String name = Input.required(t.name(), "팀룸 이름");
        int capacity = capacity(t.capacity());
        boolean open = t.open() == null || t.open();
        LocalDateTime now = now();
        reservations.transaction(c -> {
            Optional<TeamRoom> locked = reservations.lockTeamRoom(c, id);
            if (locked.isEmpty()) {
                throw notFound("TEAMROOM_NOT_FOUND", "없는 팀룸입니다.");
            }
            int over = dao.headcountAbove(c, id, capacity, now);
            if (over > 0) {
                throw rule("CAPACITY_RESERVED", "정원(" + capacity + "명)보다 인원이 많은 남은 예약이 " + over
                        + "건 있습니다.");
            }
            dao.updateTeamRoom(c, id, name, capacity, open);
            return null;
        });
        return teamRoom(id);
    }

    // ---------- 미디어 자료 ----------

    /** 등록일은 등록한 날. */
    public MediaInfo createMedia(MediaForm m) {
        String type = Input.required(m.type(), "유형");
        String title = Input.required(m.title(), "제목");
        String author = Input.optional(m.author(), "감독·저자");
        String location = Input.optional(m.location(), "보관 위치");
        LocalDateTime now = now();
        int id = reservations.transaction(c -> {
            int newId = dao.nextId(c, "media", "MediaID");
            dao.insertMedia(c, newId, type, title, author, location, now.toLocalDate());
            return newId;
        });
        return mediaItem(id);
    }

    /** 남은 예약이 있으면 유형은 못 바꾼다 (배정된 감상 좌석의 유형과 어긋나므로). 등록일은 그대로. */
    public MediaInfo updateMedia(MediaForm m) {
        int id = Input.id(m.mediaId(), "미디어 자료");
        String type = Input.required(m.type(), "유형");
        String title = Input.required(m.title(), "제목");
        String author = Input.optional(m.author(), "감독·저자");
        String location = Input.optional(m.location(), "보관 위치");
        LocalDateTime now = now();
        reservations.transaction(c -> {
            String current = dao.lockMediaType(c, id)
                    .orElseThrow(() -> notFound("MEDIA_NOT_FOUND", "없는 미디어 자료입니다."));
            if (!current.equals(type)) {
                int left = dao.remainingMedia(c, id, now);
                if (left > 0) {
                    throw rule("MEDIA_RESERVED", "남은 예약이 " + left + "건 있어 유형을 바꿀 수 없습니다.");
                }
            }
            dao.updateMedia(c, id, type, title, author, location);
            return null;
        });
        return mediaItem(id);
    }

    // ---------- 감상 좌석 ----------

    /** 좌석 번호는 다음 번호로 매긴다. */
    public MediaSeat createMediaSeat(MediaSeatForm s) {
        String type = Input.required(s.type(), "유형");
        String location = Input.optional(s.location(), "위치");
        int number = reservations.transaction(c -> {
            int next = dao.nextId(c, "mediauseseat", "MediaRoomSeatNumber");
            dao.insertSeat(c, next, location, type);
            return next;
        });
        return mediaSeat(number);
    }

    public MediaSeat updateMediaSeat(MediaSeatForm s) {
        int number = Input.id(s.seatNumber(), "감상 좌석");
        String type = Input.required(s.type(), "유형");
        String location = Input.optional(s.location(), "위치");
        LocalDateTime now = now();
        reservations.transaction(c -> {
            String current = dao.lockSeatType(c, number)
                    .orElseThrow(() -> notFound("MEDIA_SEAT_NOT_FOUND", "없는 감상 좌석입니다."));
            if (!current.equals(type)) {
                int left = dao.remainingSeat(c, number, now);
                if (left > 0) {
                    throw rule("SEAT_RESERVED", "남은 예약이 " + left + "건 있어 유형을 바꿀 수 없습니다.");
                }
            }
            dao.updateSeat(c, number, location, type);
            return null;
        });
        return mediaSeat(number);
    }

    // ---------- 조회 도우미 ----------

    private Facility facility(int id) {
        return dao.facility(id, now()).orElseThrow(() -> notFound("FACILITY_NOT_FOUND", "없는 시설입니다."));
    }

    private TeamRoomInfo teamRoom(int id) {
        return dao.teamRoom(id, now()).orElseThrow(() -> notFound("TEAMROOM_NOT_FOUND", "없는 팀룸입니다."));
    }

    private MediaInfo mediaItem(int id) {
        return dao.mediaItem(id, now()).orElseThrow(() -> notFound("MEDIA_NOT_FOUND", "없는 미디어 자료입니다."));
    }

    private MediaSeat mediaSeat(int number) {
        return dao.mediaSeat(number, now())
                .orElseThrow(() -> notFound("MEDIA_SEAT_NOT_FOUND", "없는 감상 좌석입니다."));
    }

    // ---------- 입력 검사 ----------

    private static int seats(int seats) {
        if (seats < 1 || seats > MAX_SEATS) {
            throw ServiceException.invalid("좌석 수는 1~" + MAX_SEATS + "석입니다.");
        }
        return seats;
    }

    private static int capacity(Integer capacity) {
        if (capacity == null || capacity < MIN_CAPACITY || capacity > MAX_CAPACITY) {
            throw ServiceException.invalid("정원은 " + MIN_CAPACITY + "~" + MAX_CAPACITY + "명입니다.");
        }
        return capacity;
    }

    private Integer manager(Integer employeeId) {
        if (employeeId != null && employees.findById(employeeId).isEmpty()) {
            throw new ServiceException(Kind.INVALID_INPUT, "MANAGER_NOT_FOUND", "없는 직원 번호입니다: " + employeeId);
        }
        return employeeId;
    }

    private static ServiceException rule(String code, String message) {
        return new ServiceException(Kind.RULE_VIOLATION, code, message);
    }

    private static ServiceException notFound(String code, String message) {
        return new ServiceException(Kind.NOT_FOUND, code, message);
    }
}
