package library.web;

import java.time.LocalDate;
import java.util.List;
import library.model.Loan;
import library.model.LoanPolicy;
import library.model.Member;
import library.model.MemberDetail;
import library.model.PastLoan;

/** 회원 대출 현황을 화면에 보낼 모양. 대출 가능 여부의 한국어 이름과 대출 규칙을 덧붙인다. */
record MemberDetailView(Member member, String borrowCheck, String borrowCheckLabel, LocalDate penaltyUntil,
                        List<Loan> loans, List<PastLoan> history, LoanPolicy policy) {

    static MemberDetailView of(MemberDetail d, LoanPolicy policy) {
        return new MemberDetailView(d.member(), d.borrowCheck().name(), d.borrowCheck().label(),
                d.penaltyUntil(), d.loans(), d.history(), policy);
    }
}
