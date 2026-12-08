package library.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import library.dao.LostItemDao;
import library.db.Database;
import library.model.LostItem;
import library.service.ServiceException.Kind;

/**
 * 습득물: 직원의 등록·수정·처리(반환·처분), 이용자의 보관 중 목록 조회.
 * 이용자에게는 종류·장소·습득일만 보여 주고, 본인 확인은 안내데스크에서 한다.
 */
public final class LostItemService {
    /** 이 날수보다 오래 보관 중이면 직원 목록에 표시한다(처분 검토). */
    public static final int LONG_KEPT_DAYS = 30;

    public enum Status {
        KEPT("보관 중"), RETURNED("반환"), DISPOSED("처분");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** 직원 화면의 습득물. longKept: 보관 중이고 습득 후 30일이 지남. */
    public record LostItemView(int lostItemId, String type, String foundLocation, LocalDate foundDate, String status,
                               String statusLabel, LocalDate processedDate, String note, boolean longKept) {
    }

    /** 이용자 화면의 습득물. */
    public record PublicLostItem(int lostItemId, String type, String foundLocation, LocalDate foundDate) {
    }

    /** 등록·수정 입력. 등록할 때 lostItemId·status·note 는 무시하고, foundDate 가 없으면 오늘. */
    public record LostItemForm(Integer lostItemId, String type, String foundLocation, LocalDate foundDate,
                               String status, String note) {
    }

    private final LostItemDao dao;
    private final Clock clock;

    public LostItemService(Database db, Clock clock) {
        this.dao = new LostItemDao(db);
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    public List<PublicLostItem> publicList(String q) {
        return dao.find(Status.KEPT.name(), query(q)).stream()
                .map(i -> new PublicLostItem(i.lostItemId(), i.type(), i.foundLocation(), i.foundDate())).toList();
    }

    /** @param rawStatus KEPT·RETURNED·DISPOSED, 비우면 모두 */
    public List<LostItemView> list(String rawStatus, String q) {
        Status status = rawStatus == null || rawStatus.isBlank() ? null : status(rawStatus);
        LocalDate today = today();
        return dao.find(status == null ? null : status.name(), query(q)).stream().map(i -> view(i, today)).toList();
    }

    public LostItemView create(LostItemForm f) {
        String type = Input.required(f.type(), "종류");
        String location = Input.required(f.foundLocation(), "습득 장소");
        LocalDate found = foundDate(f.foundDate());
        int id = dao.transaction(c -> dao.insert(c, type, location, found));
        return item(id);
    }

    /**
     * 내용 수정과 처리. 반환·처분으로 바꾸면 처리일 = 오늘, 보관 중으로 되돌리면 처리일·메모를 지운다.
     * 상태가 그대로면 처리일도 그대로다.
     */
    public LostItemView update(LostItemForm f) {
        int id = Input.id(f.lostItemId(), "습득물");
        String type = Input.required(f.type(), "종류");
        String location = Input.required(f.foundLocation(), "습득 장소");
        LocalDate found = foundDate(f.foundDate());
        Status status = f.status() == null ? null : status(f.status());
        String note = Input.optional(f.note(), "메모");
        LocalDate today = today();
        dao.transaction(c -> {
            LostItem old = dao.lock(c, id).orElseThrow(() ->
                    new ServiceException(Kind.NOT_FOUND, "LOST_ITEM_NOT_FOUND", "없는 습득물입니다."));
            Status next = status == null ? Status.valueOf(old.status()) : status;
            LostItem saved;
            if (next == Status.KEPT) {
                saved = new LostItem(id, type, location, found, next.name(), null, null);
            } else {
                LocalDate processed = next.name().equals(old.status()) && old.processedDate() != null
                        ? old.processedDate() : today;
                saved = new LostItem(id, type, location, found, next.name(), processed, note);
            }
            dao.update(c, saved);
            return null;
        });
        return item(id);
    }

    private LostItemView item(int id) {
        return dao.item(id).map(i -> view(i, today()))
                .orElseThrow(() -> new ServiceException(Kind.NOT_FOUND, "LOST_ITEM_NOT_FOUND", "없는 습득물입니다."));
    }

    private static LostItemView view(LostItem i, LocalDate today) {
        Status s = Status.valueOf(i.status());
        boolean longKept = s == Status.KEPT && i.foundDate() != null
                && i.foundDate().isBefore(today.minusDays(LONG_KEPT_DAYS));
        return new LostItemView(i.lostItemId(), i.type(), i.foundLocation(), i.foundDate(), s.name(), s.label(),
                i.processedDate(), i.note(), longKept);
    }

    private LocalDate foundDate(LocalDate value) {
        LocalDate today = today();
        if (value == null) {
            return today;
        }
        if (value.isAfter(today)) {
            throw ServiceException.invalid("습득일은 오늘이나 그 전이어야 합니다.");
        }
        return value;
    }

    private static Status status(String raw) {
        try {
            return Status.valueOf(raw.strip());
        } catch (IllegalArgumentException e) {
            throw ServiceException.invalid("알 수 없는 처리 상태입니다: " + raw);
        }
    }

    private static String query(String q) {
        return q == null || q.isBlank() ? null : q.strip();
    }
}
