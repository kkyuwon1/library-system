package library.model;

/**
 * 예약 종류와 종류별 규칙.
 *
 * @param daysAhead 오늘부터 며칠 뒤까지 예약할 수 있는지 (1 이면 오늘·내일)
 */
public enum ReservationKind {
    SEAT("열람실", 1, 1, 4),
    TEAMROOM("팀룸", 6, 1, 3),
    MEDIA("미디어", 6, 1, 2);

    /** 운영 시간: 09시에 열고 22시에 닫는다. 예약은 정시에 시작한다. */
    public static final int OPEN_HOUR = 9;
    public static final int CLOSE_HOUR = 22;

    private final String label;
    private final int daysAhead;
    private final int minHours;
    private final int maxHours;

    ReservationKind(String label, int daysAhead, int minHours, int maxHours) {
        this.label = label;
        this.daysAhead = daysAhead;
        this.minHours = minHours;
        this.maxHours = maxHours;
    }

    public String label() {
        return label;
    }

    public int daysAhead() {
        return daysAhead;
    }

    public int minHours() {
        return minHours;
    }

    public int maxHours() {
        return maxHours;
    }
}
