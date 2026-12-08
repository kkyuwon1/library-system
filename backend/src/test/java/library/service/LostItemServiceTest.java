package library.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import library.TestDatabase;
import library.service.LostItemService.LostItemForm;
import library.service.LostItemService.LostItemView;
import library.service.LostItemService.PublicLostItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** 오늘 = 2030-01-07. fixture 에는 습득물이 없다. */
class LostItemServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2030, 1, 7);

    private LostItemService items;

    @BeforeEach
    void setUp() {
        items = new LostItemService(TestDatabase.fresh(),
                Clock.fixed(TODAY.atTime(10, 30).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }

    private static void assertRule(String code, Executable action) {
        ServiceException e = assertThrows(ServiceException.class, action);
        assertEquals(code, e.code(), e.getMessage());
    }

    private LostItemView add(String type, String place, LocalDate found) {
        return items.create(new LostItemForm(null, type, place, found, null, null));
    }

    @Test
    void newItemIsKeptFromToday() {
        LostItemView v = add(" 우산 ", "로비", null);

        assertEquals(1, v.lostItemId());
        assertEquals("우산", v.type());
        assertEquals(TODAY, v.foundDate());
        assertEquals("KEPT", v.status());
        assertEquals("보관 중", v.statusLabel());
        assertNull(v.processedDate());
        assertFalse(v.longKept());
    }

    @Test
    void inputIsChecked() {
        assertRule("INVALID_INPUT", () -> add("우산", "로비", TODAY.plusDays(1)));
        assertRule("INVALID_INPUT", () -> add("", "로비", null));
        assertRule("INVALID_INPUT", () -> add("우산", " ", null));
        LostItemView v = add("우산", "로비", null);
        assertRule("INVALID_INPUT", () -> items.update(new LostItemForm(v.lostItemId(), "우산", "로비", TODAY, "LOST", null)));
        assertRule("LOST_ITEM_NOT_FOUND", () -> items.update(new LostItemForm(99, "우산", "로비", TODAY, "KEPT", null)));
        assertRule("INVALID_INPUT", () -> items.list("BAD", null));
    }

    @Test
    void returningRecordsTodayAndRevertingClearsIt() {
        LostItemView v = add("지갑", "열람실", TODAY.minusDays(3));

        LostItemView returned = items.update(new LostItemForm(v.lostItemId(), "지갑", "열람실", TODAY.minusDays(3),
                "RETURNED", "본인 확인"));
        assertEquals("반환", returned.statusLabel());
        assertEquals(TODAY, returned.processedDate());
        assertEquals("본인 확인", returned.note());

        LostItemView kept = items.update(new LostItemForm(v.lostItemId(), "지갑", "열람실", TODAY.minusDays(3), "KEPT", "메모"));
        assertEquals("KEPT", kept.status());
        assertNull(kept.processedDate());
        assertNull(kept.note());

        assertEquals("처분", items.update(new LostItemForm(v.lostItemId(), "지갑", "열람실", TODAY.minusDays(3),
                "DISPOSED", "경찰서 이관")).statusLabel());
    }

    @Test
    void publicListShowsOnlyKeptItems() {
        add("우산", "로비", TODAY.minusDays(1));
        add("검정 우산", "열람실", TODAY);
        LostItemView wallet = add("지갑", "우산꽂이 옆", TODAY.minusDays(2));
        items.update(new LostItemForm(wallet.lostItemId(), "지갑", "우산꽂이 옆", TODAY.minusDays(2), "RETURNED", "반환"));

        List<PublicLostItem> all = items.publicList(null);

        assertEquals(List.of("검정 우산", "우산"), all.stream().map(PublicLostItem::type).toList());
        assertEquals(2, items.publicList("우산").size());
        assertEquals(1, items.publicList("열람실").size());
    }

    @Test
    void staffListFiltersByStatusAndMarksLongKeptItems() {
        LostItemView old = add("목도리", "로비", TODAY.minusDays(31));
        LostItemView recent = add("장갑", "로비", TODAY.minusDays(29));
        LostItemView done = add("모자", "로비", TODAY.minusDays(40));
        items.update(new LostItemForm(done.lostItemId(), "모자", "로비", TODAY.minusDays(40), "DISPOSED", null));

        List<LostItemView> kept = items.list("KEPT", null);

        assertEquals(List.of(recent.lostItemId(), old.lostItemId()), kept.stream().map(LostItemView::lostItemId).toList());
        assertTrue(kept.get(1).longKept());
        assertFalse(kept.get(0).longKept());
        assertEquals(3, items.list(null, null).size());
        assertEquals(1, items.list("DISPOSED", "모자").size());
        assertFalse(items.list(null, "모자").get(0).longKept());
    }
}
