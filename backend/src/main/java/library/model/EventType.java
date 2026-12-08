package library.model;

import java.time.LocalDate;

/** 행사 유형. condition 은 ParticipationCondition(참가 조건), holdingUntil 은 HoldingPeriod(운영 기한, 비면 제한 없음). */
public record EventType(int eventTypeId, String name, String condition, LocalDate holdingUntil) {
}
