package library.service;

/** 입력 글자 검사 공통. 메시지의 조사(을·를, 은·는)는 낱말 끝 받침에 맞춘다. */
final class Input {
    static final int MAX_TEXT = 255;

    private Input() {
    }

    /** 앞뒤 공백을 뺀 값. 비었으면 "{label}을 입력해 주세요." */
    static String required(String value, String label) {
        String v = optional(value, label);
        if (v == null) {
            throw ServiceException.invalid(label + particle(label, "을", "를") + " 입력해 주세요.");
        }
        return v;
    }

    /** 앞뒤 공백을 뺀 값, 비었으면 null. 255자를 넘으면 오류. */
    static String optional(String value, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        if (v.length() > MAX_TEXT) {
            throw ServiceException.invalid(label + particle(label, "은", "는") + " " + MAX_TEXT + "자까지 입력할 수 있습니다.");
        }
        return v;
    }

    static int id(Integer id, String label) {
        if (id == null) {
            throw ServiceException.invalid(label + " 번호가 없습니다.");
        }
        return id;
    }

    /** 연락처: 비우면 null, 아니면 숫자와 하이픈 9~13자. */
    static String phone(String value) {
        String v = optional(value, "연락처");
        if (v != null && !v.matches("[0-9-]{9,13}")) {
            throw ServiceException.invalid("연락처: 숫자와 하이픈 9~13자 (예: 010-1234-5678)");
        }
        return v;
    }

    /**
     * 시간 길이(시간 단위, 30분 단위)를 time 열에 넣을 값으로. 예: 2.5 → 02:30.
     * min~max 시간 밖이거나 30분 단위가 아니면 오류.
     */
    static java.time.LocalTime hours(Double value, String label, double min, double max) {
        if (value == null) {
            throw ServiceException.invalid(label + particle(label, "을", "를") + " 입력해 주세요.");
        }
        double half = value * 2;
        if (value < min || value > max || half != Math.rint(half)) {
            throw ServiceException.invalid(label + ": " + plain(min) + "~" + plain(max) + "시간, 30분 단위");
        }
        int minutes = (int) Math.round(value * 60);
        return java.time.LocalTime.of(minutes / 60, minutes % 60);
    }

    /** time 열의 길이를 시간 수로. 02:30 → 2.5 */
    static double hoursOf(java.time.LocalTime t) {
        return t == null ? 0 : t.getHour() + t.getMinute() / 60.0;
    }

    private static String plain(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    /** 마지막 글자에 받침이 있으면 withFinal(을·은), 없으면 without(를·는). */
    static String particle(String word, String withFinal, String without) {
        char last = word.charAt(word.length() - 1);
        boolean hasFinal = last >= '가' && last <= '힣' && (last - '가') % 28 != 0;
        return hasFinal ? withFinal : without;
    }
}
