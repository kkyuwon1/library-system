package library.web;

import java.time.LocalDateTime;
import library.model.Reservation;

/** 예약 JSON. 상태는 지금 시각 기준: UPCOMING(예정), IN_USE(이용 중), ENDED(종료). */
record ReservationView(String kind, String kindLabel, int id, String memberId, String memberName, String place,
                       String detail, LocalDateTime start, LocalDateTime end, String state, String stateLabel) {

    static ReservationView of(Reservation r, LocalDateTime now) {
        String state;
        String label;
        if (now.isBefore(r.start())) {
            state = "UPCOMING";
            label = "예정";
        } else if (now.isBefore(r.end())) {
            state = "IN_USE";
            label = "이용 중";
        } else {
            state = "ENDED";
            label = "종료";
        }
        return new ReservationView(r.kind().name(), r.kind().label(), r.id(), r.memberId(), r.memberName(),
                r.place(), r.detail(), r.start(), r.end(), state, label);
    }
}
