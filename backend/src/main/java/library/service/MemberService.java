package library.service;

import java.util.List;
import java.util.Locale;
import library.dao.LoanDao;
import library.dao.MemberDao;
import library.db.Database;
import library.model.Member;
import library.model.MemberSummary;
import library.service.ServiceException.Kind;

/** 회원 목록·등록·정보 수정. */
public final class MemberService {
    private static final int MAX_NAME = 50;

    private final MemberDao members;
    private final LoanDao loans;

    public MemberService(Database db) {
        this.members = new MemberDao(db);
        this.loans = new LoanDao(db);
    }

    /**
     * @param filter all(또는 빈 값), borrowing, overdue, penalty
     */
    public List<MemberSummary> list(String keyword, String filter) {
        MemberDao.Filter f;
        try {
            f = filter == null || filter.isBlank()
                    ? MemberDao.Filter.ALL
                    : MemberDao.Filter.valueOf(filter.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ServiceException.invalid("알 수 없는 필터입니다: " + filter);
        }
        loans.refreshOverdue();
        return members.list(keyword, f);
    }

    /**
     * 회원 등록. 회원ID 는 영문으로 시작해야 한다.
     * 숫자로만 된 ID 는 로그인할 때 직원 번호로 읽히므로 받지 않는다.
     */
    public Member register(Member input) {
        String id = trimToNull(input.memberId());
        if (id == null) {
            throw ServiceException.invalid("회원ID를 입력해 주세요.");
        }
        if (!id.matches("[A-Za-z][A-Za-z0-9-]{1,19}")) {
            throw ServiceException.invalid("회원ID: 영문으로 시작, 영문·숫자·하이픈 2~20자");
        }
        Member clean = new Member(id, name(input.memberName()), Input.phone(input.phoneNumber()));
        if (members.findById(id).isPresent()) {
            throw new ServiceException(Kind.RULE_VIOLATION, "DUPLICATE_MEMBER", "이미 있는 회원ID입니다: " + id);
        }
        members.insert(clean);
        return members.findById(id).orElseThrow();
    }

    /** 이름·연락처 수정 (UpdateMemberInfo 프로시저). */
    public Member update(Member input) {
        String id = trimToNull(input.memberId());
        if (id == null) {
            throw ServiceException.invalid("회원ID를 입력해 주세요.");
        }
        Member current = members.findById(id).orElseThrow(() ->
                new ServiceException(Kind.NOT_FOUND, "MEMBER_NOT_FOUND", "없는 회원ID입니다: " + id));
        members.update(new Member(current.memberId(), name(input.memberName()), Input.phone(input.phoneNumber())));
        return members.findById(current.memberId()).orElseThrow();
    }

    private static String name(String value) {
        String v = trimToNull(value);
        if (v == null) {
            throw ServiceException.invalid("이름을 입력해 주세요.");
        }
        if (v.length() > MAX_NAME) {
            throw ServiceException.invalid("이름은 " + MAX_NAME + "자 이하");
        }
        return v;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String v = value.strip();
        return v.isEmpty() ? null : v;
    }
}
