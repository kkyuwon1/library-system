package library.web;

import java.util.Arrays;
import java.util.List;
import library.model.ReservationKind;

/** 화면이 날짜·시간 선택지를 만들 때 쓰는 예약 규칙. */
record ReservationRulesView(int openHour, int closeHour, List<KindRule> kinds) {

    record KindRule(String kind, String label, int daysAhead, int minHours, int maxHours) {
    }

    static ReservationRulesView current() {
        return new ReservationRulesView(ReservationKind.OPEN_HOUR, ReservationKind.CLOSE_HOUR,
                Arrays.stream(ReservationKind.values())
                        .map(k -> new KindRule(k.name(), k.label(), k.daysAhead(), k.minHours(), k.maxHours()))
                        .toList());
    }
}
