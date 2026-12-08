# 2단계-가: 대출·반납·연장·연체와 회원 관리 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 직원이 대출·반납을 처리하고 회원을 관리하며, 회원은 내 서재에서 대출 현황을 보고 직접 연장한다. 연체·대출 정지가 자동으로 기록된다.

**Architecture:** 대출 규칙 판정과 반납 뒷처리는 리포트처럼 MySQL 함수·프로시저·트리거가 맡고, 자바 서비스는 그것을 부르고 결과를 한국어 메시지로 바꾼다. 규칙 숫자(권수, 기간)는 자바 `LoanPolicy` 한 곳에 두고 함수·프로시저에 인자로 넘긴다.

**Tech Stack:** MySQL 8.0 저장 프로그램(DELIMITER), JDBC `CallableStatement`, 기존 웹 연결부

설계 문서: `docs/superpowers/specs/2026-12-04-library-system-design.md` (4절 대출 규칙)

2단계-나(다음 묶음): 희망 도서 신청·처리와 구비 트리거, 추천·기증 도서, 도서 수정·분실·대출불가 처리, 최근 3달 최다 대출 도서.

---

## 스키마 보완 (`sql/02_improvements.sql`)

| 변경 | 이유 |
|---|---|
| `borrowedbooks.RenewCount int NOT NULL DEFAULT 0` | 연장 횟수(최대 2회) 기록 |
| `loanhistory` 표 추가 (LoanID 자동 증가, BookID, MemberID, BorrowDate, DueDate, ReturnDate, OverdueDays, RenewCount) | 반납하면 `borrowedbooks` 행이 사라져 이력이 남지 않던 문제 |

## 저장 프로그램 (`sql/03_routines.sql`, 리포트 2.3절 기준)

| 이름 | 종류 | 하는 일 | 리포트 대응 |
|---|---|---|---|
| `CheckCanBorrow(member, max)` | 함수 | `OK` / `PENALTY`(정지 중) / `OVERDUE`(연체 도서 있음) / `LIMIT`(권수 초과) | 추가 대출 여부 확인 함수 |
| `ExtendLoan(book, days, max, OUT result)` | 프로시저 | 대출 중·연체 아님·정지 아님·횟수 남음이면 반납 예정일 연장 | 도서 대출 연장 함수 (데이터를 바꾸므로 프로시저로) |
| `RefreshOverdue()` | 프로시저 | 기한 지난 대출을 `unreturnedbooks`에 반영, 끝난 정지를 `latemembers`에서 삭제 | 미반납 도서 추가 + 연체 종료 시 삭제 프로시저 |
| `UpdateMemberInfo(id, name, phone)` | 프로시저 | 회원 이름·연락처 수정 | 회원 정보 업데이트 프로시저 |
| `trg_borrowedbooks_after_delete` | 트리거 | 반납(삭제) 시 이력 기록, 미반납 목록에서 삭제, 늦었으면 늦은 날수만큼 정지 | 반납 시 삭제 및 연체자 추가 트리거 |

`SqlSplitter`가 `DELIMITER` 줄을 이해하도록 고친다.

## API

| 메서드·주소 | 권한 | 설명 |
|---|---|---|
| `GET /api/user/my` | 회원 | 내 상태, 대출 중인 책, 지난 대출, 대출 규칙 |
| `POST /api/user/my/renew` `{bookId}` | 회원 | 내 책 연장 |
| `POST /api/staff/loans` `{memberId, bookId}` | 직원 | 대출 |
| `POST /api/staff/returns` `{bookId}` | 직원 | 반납. 연체 일수와 정지 종료일을 돌려줌 |
| `POST /api/staff/renewals` `{bookId}` | 직원 | 연장 |
| `GET /api/staff/overdue` | 직원 | 연체 중인 대출 (`unreturnedbooks`) |
| `GET /api/staff/members?q=&filter=` | 직원 | 회원 목록. filter: `borrowing`, `overdue`, `penalty` |
| `GET /api/staff/member?id=` | 직원 | 회원 상세 (상태, 대출 중, 지난 대출) |
| `POST /api/staff/members` | 직원 | 회원 등록 |
| `PUT /api/staff/member` | 직원 | 회원 정보 수정 (`UpdateMemberInfo`) |

오류 코드: `MEMBER_NOT_FOUND`·`BOOK_NOT_FOUND`(404), `BORROW_PENALTY`·`BORROW_OVERDUE`·`BORROW_LIMIT`·`BOOK_NOT_AVAILABLE`·`NOT_BORROWED`·`RENEW_LIMIT`·`RENEW_OVERDUE`·`RENEW_PENALTY`·`DUPLICATE_MEMBER`(409), `MEMBER_ONLY`(403).

## 회원 등록 규칙

- 회원ID: 영문으로 시작, 영문·숫자·하이픈 2~20자. 숫자만으로 된 ID는 직원 번호와 겹칠 수 있어 받지 않는다.
- 이름: 필수, 50자 이하. 연락처: 선택, 숫자와 하이픈 9~13자.

## 화면

- 이용자 `my.html` (내 서재): 상태 요약(대출 n/2권, 정지·연체 안내), 대출 중인 책(반납 예정일, D-day, 연장 버튼과 남은 횟수), 지난 대출. 로그인 안 했으면 로그인으로, 직원이면 안내.
- 직원 `desk.html` (대출·반납): 회원 ID로 회원 불러오기 → 상태와 대출 중인 책(반납·연장 버튼), 도서ID로 대출. 별도 칸에서 도서ID만으로 바로 반납. 연체 중인 대출 목록.
- 직원 `members.html` (회원 관리): 검색·필터 표, 행을 누르면 상세(대출 중, 지난 대출), 신규 등록·정보 수정 창.

## 테스트

- `SqlSplitterTest`: DELIMITER 전환
- `SchemaInstallerTest`: 함수·프로시저·트리거가 설치됨
- `LoanServiceTest`: 대출 정상·권수 초과·정지·연체·도서 상태별 거절·없는 회원/도서, 정시 반납·늦은 반납(이력, 정지일, 미반납 목록 정리)·대출 중 아닌 책, 연장 정상·횟수 초과·연체·정지·남의 책
- `MemberServiceTest`: 등록 정상·숫자 ID 거절·중복·연락처 형식, 수정, 필터, 상세
- `WebServerTest`: 새 API의 권한(회원/직원/비로그인)과 대표 성공·실패

---

## 결과 (2026-12-08 완료)

- 전체 테스트 118개 통과 (`.\mvnw.cmd -B test`).
- 브라우저 확인 (샘플 DB):
  - 회원 M0001 내 서재: 대출 2/2권 "대출 한도 도달", 연장 버튼으로 B0008 연장 → 2/2회, "연장 불가"로 바뀜.
  - 직원 1001 데스크: M0004 의 연체 B0012 반납 → "연체 6일 · 12월 14일부터 대출 가능", 이어진 대출 시도는 "대출 정지 중" 으로 거절, 연체 목록 0건. M0006 에 B0002 대출 성공.
  - 직원 회원 관리: 필터·상태 배지, M0009 등록, M0001 상세(대출 중·이력)와 정보 수정(`UpdateMemberInfo`).
  - 확인 뒤 `SetupDb --reset` 으로 샘플 데이터 복원.

계획과 달라진 점:
- 저장 프로그램은 폴더 대신 `sql/03_routines.sql` 한 파일. `SchemaInstaller.applySchema` 가 01·02·03 을 적용.
- `WebServer` 시작 시 `CheckCanBorrow` 가 없으면(예전 DB) `SetupDb --reset` 안내 후 종료.
- 대출 정지 날짜(`PenaltyDueDate`)는 "다시 빌릴 수 있는 날". 직원 화면 배지는 "대출 정지 · 12.14 해제".
- 직원 화면 공통 조각 `web/staff/loan-ui.js`, 날짜·D-day 도우미 `web/common/loan.js` 추가.
- 함께 고친 것: 이용자 머리글에 회원 로그인 시 "null" 글자가 붙던 버그(`header.js`).
