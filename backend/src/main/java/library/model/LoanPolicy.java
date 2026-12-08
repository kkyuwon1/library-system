package library.model;

/**
 * 대출 규칙의 숫자. 리포트(2.1절 기능 표) 기준: 1인 2권, 연장 7일씩 최대 2회.
 * 대출 기간 14일은 리포트에 없어 정한 값이다.
 */
public record LoanPolicy(int maxBooks, int loanDays, int renewDays, int maxRenewals) {
    public static final LoanPolicy STANDARD = new LoanPolicy(2, 14, 7, 2);
}
