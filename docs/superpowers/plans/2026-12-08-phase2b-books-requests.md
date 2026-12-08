# 2단계-나: 도서 관리 보강, 희망·추천·기증 도서, 인기 도서 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 직원이 도서 정보·상태(분실·대출불가)를 고치고 추천·기증을 기록하며 희망 도서를 처리한다. 회원은 내 서재에서 희망 도서를 신청하고, 홈에서 사서 추천과 최근 3개월 인기 도서를 본다.

**Architecture:** 2단계-가와 같다. 리포트의 희망 도서 구비 트리거, 도서 재고 확인 함수, 최근 3달 최다 대출을 MySQL 저장 프로그램으로 두고 자바 서비스가 부른다.

**Tech Stack:** MySQL 8.0 저장 프로그램, JDBC, 기존 웹 연결부

설계 문서: `docs/superpowers/specs/2026-12-04-library-system-design.md`

---

## 리포트 확인 (2026-12-08)

- 희망 도서 트리거: 도서가 `books`에 등록되면 같은 서명의 희망 도서를 목록에서 삭제.
- `CheckBookStock('서명')`: 같은 서명 도서 권수를 돌려줌.
- 최근 3달 최다 대출 도서 검색: 캡처에 SQL 없음 → 새로 작성.
- `MemberHistory(memberId)`: 대출 기록을 글자로 이어 붙이는 함수. 2단계-가의 `loanhistory`와 내 서재·회원 상세 화면이 같은 역할을 하므로 따로 만들지 않는다.

## 스키마 보완 (`sql/02_improvements.sql`)

| 변경 | 이유 |
|---|---|
| `desiredbooks` 다시 만들기: `RequestID` 자동 증가 기본키, `MemberID`, `Title`, `Author`, `Publisher`, `RequestDate`, `Status`(REQUESTED·ACQUIRED·REJECTED), `BookID`(구비된 도서), `ProcessedDate`, `RejectReason` | 기본키가 회원ID라 회원당 1건만 신청 가능. 원본 표는 데이터가 없고 기본키가 외래키 색인을 겸해 ALTER 로 못 바꿔 다시 만든다 |
| `recommendedbooks`: `Title`·`Author` 삭제, `Comment`, `RecommendDate` 추가 | 제목·저자가 `books`와 중복 |
| `donatedbooks`: `DonationDate` 추가 | 기증 시기 기록 |

## 저장 프로그램 (`sql/03_routines.sql`에 추가)

| 이름 | 종류 | 하는 일 | 리포트 대응 |
|---|---|---|---|
| `trg_books_after_insert` | 트리거 | 새 도서와 서명이 같은(공백·대소문자 무시) 대기 중 희망 도서를 `ACQUIRED`로, `BookID`·처리일 기록 | 희망 도서 구비 트리거. 삭제 대신 상태 변경: 신청한 회원이 결과를 볼 수 있게 |
| `CheckBookStock(title)` | 함수 | 같은 서명 도서 중 지금 대출 가능한 권수 | 도서 재고 확인 함수 |
| `TopBorrowedBooks(months, limit)` | 프로시저 | 최근 n개월 대출 횟수(이력 + 대출 중) 상위 도서 | 최근 3달 최다 대출 도서 |

## 업무 규칙

- 도서 상태 변경: 대출 가능 ↔ 대출 불가(사유) ↔ 분실(분실일 = 오늘). 대출 중인 도서는 바꾸지 않음(`BOOK_ON_LOAN`).
- 도서 수정: 등록과 같은 검사(서명 필수, ISBN 13자리, 장르 존재), 분류명 255자 이하. 도서ID는 바꾸지 않음.
- 기증: 등록할 때 기증자 회원ID를 넣으면 `donatedbooks` 기록. 없는 회원이면 `MEMBER_NOT_FOUND`.
- 추천: 직원이 도서별 한 줄 평과 함께 추천·해제. 추천자 = 로그인한 직원.
- 희망 도서 신청: 서명 필수. 같은 회원의 대기 중 신청은 최대 3건(`REQUEST_LIMIT`), 같은 서명 중복 신청 불가(`DUPLICATE_REQUEST`), 이미 소장 중인 서명은 불가(`ALREADY_OWNED`, 대출 가능 권수 안내).
- 희망 도서 처리: 직원이 반려(사유 필수) 또는 "구비 등록"(도서 등록 창을 신청 내용으로 채움 → 등록되면 트리거가 구비 처리).

## API

| 메서드·주소 | 권한 | 설명 |
|---|---|---|
| `GET /api/user/recommendations` | 누구나 | 사서 추천 도서 |
| `GET /api/user/popular` | 누구나 | 최근 3개월 인기 도서 상위 5 |
| `GET /api/user/my/requests` | 회원 | 내 희망 도서 신청 |
| `POST /api/user/my/requests` `{title, author, publisher}` | 회원 | 희망 도서 신청 |
| `GET /api/staff/book?id=` | 직원 | 도서 상세 (분류, 상태 사유, 기증, 추천, 대출 중, 재고) |
| `PUT /api/staff/book` | 직원 | 도서 정보 수정 |
| `POST /api/staff/book/status` `{bookId, status, reason}` | 직원 | 대출 가능·대출 불가·분실로 변경 |
| `POST /api/staff/recommendations` `{bookId, comment}` | 직원 | 추천 (있으면 한 줄 평 수정) |
| `DELETE /api/staff/recommendation?bookId=` | 직원 | 추천 해제 |
| `GET /api/staff/requests?status=` | 직원 | 희망 도서 목록 |
| `POST /api/staff/requests/reject` `{requestId, reason}` | 직원 | 반려 |
| `POST /api/staff/books` | 직원 | 기존 등록에 `classification`, `donorId` 추가 |

## 화면

- 이용자 홈: "사서 추천" 카드, "최근 3개월 인기 도서" 순위.
- 이용자 내 서재: "희망 도서" 신청 칸과 내 신청 목록(대기·구비·반려와 사유).
- 직원 도서 관리: 행을 누르면 상세 창(정보 수정, 상태 변경, 추천, 기증·재고 표시). 등록 창에 분류·기증자.
- 직원 희망 도서 처리(`requests.html`): 상태 필터 표, 구비 등록·반려.

## 테스트

- `SchemaInstallerTest`: 새 트리거·함수·프로시저, 바뀐 표 열
- `BookServiceTest`: 수정, 상태 변경(대출 중 거절, 분실↔대출불가 전환, 복구), 기증 등록, 상세·재고
- `RequestServiceTest`: 신청 규칙 4가지, 구비 트리거(서명 표기 차이 무시), 반려
- `RecommendationServiceTest` 또는 `BookServiceTest` 안: 추천·해제, 인기 도서 순서
- `WebServerTest`: 새 API 권한과 대표 성공·실패

## 결과 (2026-12-08 완료)

- 전체 테스트 140개 통과 (`.\mvnw.cmd -B test`). 새 테스트: `BookManagementTest` 7, `DesiredBookServiceTest` 8, `RecommendationServiceTest` 3, `WebServerTest` +3, `SchemaInstallerTest` +1. 계획의 `RequestServiceTest`는 모델 이름을 `DesiredBook`으로 바꾸면서 `DesiredBookServiceTest`가 되었다.
- 브라우저 확인 (seed 데이터, 회원 M0001·직원 1001):
  - 이용자 홈: 사서 추천 카드 3개, 최근 3개월 인기 도서 5위까지.
  - 내 서재: 희망 도서 신청 성공, 소장 도서("데미안") 신청 시 "이미 소장 중인 도서입니다. (2권 중 대출 가능 1권)" 거절, 처리 뒤 구비 완료·반려 사유 표시.
  - 직원 도서 관리: 상세 창(상태, 분류, 재고, 누적 대출, 대출자, 기증), 대출 불가 사유 입력·복구, 추천 해제·재등록, 정보 수정(도서ID 고정), 기증자 포함 신규 등록과 없는 기증자 거절. 대출 중 도서는 상태 변경 잠김.
  - 직원 희망 도서: 대기·구비·반려·전체 필터, 사유 없는 반려 거절, 구비 등록 창(서명·저자·출판사 미리 채움) → 트리거로 신청이 구비 완료.
- 확인 후 `SetupDb --reset`으로 seed 상태로 되돌렸다.
- 화면 보완: 직원 표의 처리 버튼 칸을 `display:flex`에서 일반 표 칸으로 바꿔 행 구분선이 어긋나지 않게 했다(대출·반납 데스크에도 적용).
