# 도서관 시스템 설계

작성일: 2026-12-04

## 1. 목표

3학년 2학기 데이터베이스설계 팀프로젝트(도서관 DB, 테이블 31개)와 자바 콘솔 프로그램 3개를 바탕으로,
이용자와 도서관 직원이 **홈페이지에서 실제 MySQL 데이터를 조회하고 변경**할 수 있는 시스템으로 보완한다.

- 이용자용 사이트와 직원용 사이트는 주소, 디자인, 메뉴가 서로 다른 별도 사이트로 만든다.
- 데이터 처리는 지금처럼 자바(JDBC)로 한다.
- 정식 서버(프레임워크, 배포, 로그인 보안)는 이번 범위가 아니다. 홈페이지와 자바를 잇는 최소한의 연결부만 둔다.
- 스키마의 31개 테이블을 모두 화면으로 다루되, 단계를 나누어 진행한다.

## 2. 출발점

| 항목 | 상태 |
|---|---|
| `librarydb.sql` | 테이블 31개의 구조만 있음. 데이터, 함수, 프로시저, 트리거 없음 |
| `BookSearch.java` | 제목 완전 일치 검색. 클래스 이름이 `DBtest`라 파일명과 불일치 |
| `newBook.java` | 신규 도서 등록 |
| `returnbook.java` | 반납 (`borrowedbooks` 행 삭제) |
| 대출, 회원관리 | 자바 코드 없음 |
| 발표자료에 적힌 DB 객체 | 함수 3개, 프로시저 3개, 트리거 3개. 덤프에는 없음 |

발표자료에 적힌 DB 객체는 다음과 같다.

- 함수: 회원 대출 기록 조회, 추가 대출 여부 확인, 도서 대출 연장
- 프로시저: 회원 정보 업데이트, 연체 기간이 끝난 회원을 연체자 목록에서 삭제, 반납기한이 지난 도서를 미반납 도서 테이블에 추가
- 트리거: 희망 도서가 구비되면 희망 도서 목록에서 삭제, 시설 이용시간이 끝나면 테이블 갱신, 반납 시 대출 목록에서 삭제하고 연체였으면 연체자 목록에 추가

## 3. 구조

```
[이용자 사이트]  http://localhost:8080/        ─┐
                                                 ├─▶ [자바 프로그램 1개] ─▶ MySQL
[직원 사이트]    http://localhost:8080/staff/  ─┘
```

자바 프로그램 안은 네 층으로 나눈다. 위층은 바로 아래층만 호출한다.

| 층 | 패키지 | 역할 |
|---|---|---|
| 연결부 | `library.web` | 브라우저 요청을 받아 서비스를 호출하고 JSON으로 답한다. 정적 파일(HTML, CSS, JS)도 내려준다 |
| 서비스 | `library.service` | 업무 규칙. 대출 가능 여부, 연체 판정, 예약 시간 중복 검사. 여러 SQL을 하나의 트랜잭션으로 묶는다 |
| DAO | `library.dao` | SQL은 이 층에만 둔다. 모두 `PreparedStatement`를 쓴다 |
| DB 연결 | `library.db` | 접속 정보 읽기와 연결 생성을 한 곳에서 한다 |

데이터를 담는 클래스는 `library.model`에 자바 `record`로 둔다. 설치와 점검용 프로그램은 `library.tools`에 둔다.

### 연결부

- JDK에 들어 있는 `com.sun.net.httpserver.HttpServer`를 쓴다. 프레임워크는 쓰지 않는다.
- `127.0.0.1`에만 연다. 같은 PC의 브라우저에서만 접속된다.
- 주소 규칙
  - `/` 아래: `web/user/`의 파일
  - `/staff/` 아래: `web/staff/`의 파일
  - `/common/` 아래: `web/common/`의 파일 (두 사이트가 같이 쓰는 요청 함수)
  - `/api/user/...`: 이용자 사이트가 쓰는 API
  - `/api/staff/...`: 직원 사이트가 쓰는 API
- API를 사이트별로 나눠 두어, 나중에 정식 로그인을 붙일 때 직원 API만 따로 막을 수 있다.

### 로그인과 권한

회원과 직원 테이블에 비밀번호가 없으므로 ID만으로 로그인한다. 입력한 ID가 데이터베이스의 어느 표에 있는지로 권한이 정해진다.

| 입력한 ID | 판별 | 권한 |
|---|---|---|
| 숫자이고 `employees.EmployeeID`에 있음 | 직원 | 이용자 사이트 + 직원 사이트(`/staff/`)와 직원 API |
| `members.MemberID`에 있음 | 회원 | 이용자 사이트 (2단계부터 내 서재, 대출 등) |
| 둘 다 없음 | 로그인 실패 | |

- 숫자 ID는 직원을 먼저 찾는다. 회원 ID도 숫자로만 되어 있고 직원 번호와 같다면 직원으로 판별되므로, 회원 ID는 숫자만으로 만들지 않는다.
- 로그인하면 자바가 임의의 세션 값을 만들어 쿠키(`lib_session`, HttpOnly, SameSite=Strict)로 내려준다. 세션은 자바 메모리에만 있어 서버를 끄면 모두 로그아웃된다. 8시간 동안 요청이 없어도 끝난다.
- 직원 사이트 파일(`/staff/...`)은 서버가 막는다. 로그인하지 않았으면 로그인 화면으로, 회원으로 로그인했으면 "직원만 쓸 수 있다"는 안내와 함께 로그인 화면으로 보낸다.
- 직원 API(`/api/staff/...`)는 로그인하지 않았으면 401 `LOGIN_REQUIRED`, 회원이면 403 `STAFF_ONLY`.
- 인사 API(`/api/staff/hr/...`, 4단계-나)는 인사 권한 부서(`departments.HRAccess`, 샘플은 행정지원과)의 직원만 쓴다. 요청마다 DB에서 다시 확인하고, 아니면 403 `HR_ONLY`. 직원 사이트의 "인사" 메뉴도 그 부서에만 보인다.
- 다른 사이트에서 보낸 요청을 막기 위해, GET이 아닌 API 요청에 `Origin` 헤더가 있으면 이 서버 주소와 같아야 한다.
- 비밀번호가 없으므로 보안 장치로는 부족하다. 내 PC(127.0.0.1) 밖으로 열지 않는다. 비밀번호는 정식 서버 단계에서 `members`, `employees`에 열을 추가해 붙인다.

| API | 설명 |
|---|---|
| `POST /api/auth/login` `{id}` | 성공하면 200 `{role, id, name, department, hr}`와 쿠키(`hr`: 인사 권한 부서인지, 메뉴 표시용). 실패하면 401 `UNKNOWN_ID` |
| `POST /api/auth/logout` | 세션을 지우고 쿠키를 비운다 |
| `GET /api/auth/me` | 로그인 상태면 위와 같은 정보, 아니면 `null` |

## 4. 데이터베이스

### 데이터베이스 이름

- 새 데이터베이스 `library_system`을 쓴다. 이름은 `db.properties`에서 바꿀 수 있다.
- 수업 때 만든 `librarydb`는 읽기만 하고 바꾸지 않는다. `SchemaInstaller`가 이 이름을 거부한다.
- 0단계 점검 결과(2026-12-04): 이 PC의 MySQL에는 `librarydb`가 없었다. 가져올 데이터와 함수·프로시저·트리거가 없으므로, 샘플 데이터는 새로 만들고 함수·프로시저·트리거는 2단계에서 발표자료의 목록을 기준으로 새로 작성한다.
- 자동 테스트는 `library_system_test`에서 실행한다. 실제 데이터에 닿지 않는다.

### 스크립트

`sql/` 폴더의 파일을 번호 순서대로 적용한다.

| 파일 | 내용 |
|---|---|
| `01_schema.sql` | 제출 당시 스키마 그대로 |
| `02_improvements.sql` | 스키마 보완. 단계별로 추가한다 |
| `03_routines.sql` | 함수, 프로시저, 트리거 (`DELIMITER` 사용. `SqlSplitter`가 처리) |
| `04_seed.sql` | 샘플 데이터 |

`library.tools.SetupDb`가 데이터베이스를 만들고 스크립트를 적용한다.
이미 데이터베이스가 있으면 아무것도 하지 않고 알려 준다. 지우고 다시 만들려면 `--reset`을 붙인다.

### 접속 정보

`backend/db.properties`에서 읽는다. 이 파일은 `.gitignore`에 등록해 git에 올라가지 않게 한다.
`db.properties.example`을 함께 두어 필요한 항목을 알 수 있게 한다.
비밀번호는 소스 코드에 적지 않는다.

### 스키마 보완 목록

원본 스키마는 그대로 두고 `02_improvements.sql`에서 고친다.

| 문제 | 보완 | 단계 |
|---|---|---|
| 반납하면 `borrowedbooks` 행이 삭제되어 대출 이력이 없음 | `loanhistory` 테이블 추가. 반납 트리거가 기록 | 2 |
| `books.ISBN`이 `int`라 13자리 ISBN이 들어가지 않음 | `varchar(13)`으로 변경 | 0 |
| `desiredbooks` 기본키가 회원ID라 회원당 1건만 신청 가능 | 신청 번호(자동 증가)를 기본키로 | 2 |
| 연장 횟수를 기록할 곳이 없음 | `borrowedbooks.RenewCount` 추가 | 2 |
| `recommendedbooks`에 제목·저자가 `books`와 중복 | 중복 열 제거, 조회 시 조인 | 2 |
| 예약 테이블 기본키 때문에 같은 회원이 같은 대상을 다시 예약할 수 없음 | 예약 표 4개를 예약 번호(자동 증가) 기본키로 다시 만듦. 팀룸 예약에 시작 시각·인원, 미디어 좌석 예약 시각을 datetime 으로 | 3 |
| `availablerooms.RoomName`이 시설명과 중복, `SeatNumber`는 뜻 없음 | 두 열 삭제. 열람실 이름은 `libraryfacilities`에서 | 3 |
| 예약 시간 중복을 막는 장치가 없음 | 서비스 층에서 겹침 검사 | 3 |
| `libraryfacilities.ManagerID` 에 외래키 없음 | 외래키 추가 (`employees`, 비워 둘 수 있음) | 3(나) |
| `events`에 장소·시각 없음, 회원 신청 표 없음 | `StartTime`·`Location` 추가, `eventapplications` 표 추가(정원은 트리거로도 검사) | 4(가) |
| `lostitems`에 처리 상태 없음 | `Status`(보관 중·반환·처분)·`ProcessedDate`·`Note` 추가 | 4(가) |
| `publicserviceworkers.EmployeeID`에 외래키 없음, `managers`와 같은 사실을 두 번 적음 | 외래키 추가(필수), `managers` 삭제(사용자 결정), `Department` 글자 삭제(담당 직원 부서로), 소집일 `ServiceStartDate` 추가 | 4(나) |
| `employeevacationusage`에 기본키 없음, 일수·기간이 어긋날 수 있음 | `VacationID` 자동 증가 기본키, 일수 = 기간 날수 검사, 기간 겹침은 트리거로도 검사 | 4(나) |
| `volunteer`에 봉사일·인정 시간이 한 사람에 하나뿐 | 활동 기록 표 `volunteeractivities`로 나눔, `Department` 글자 삭제 | 4(나) |
| 인사 권한을 판단할 근거 없음 | `departments.HRAccess` 추가 | 4(나) |

각 단계를 시작할 때 해당 테이블을 다시 살펴보고, 여기 없는 문제가 나오면 이 표에 추가한 뒤 진행한다.

### 대출 규칙

팀프로젝트 리포트(1.2 핵심 기능 표, 2.3 함수 캡처)를 따른다. 리포트에 없는 값만 기본값으로 정했다. 한 곳(`LoanPolicy`)에 모아 두어 쉽게 바꿀 수 있게 한다.

| 규칙 | 값 | 출처 |
|---|---|---|
| 1인당 동시 대출 권수 | 2권 (대출 중 2권 이상이면 대출 불가) | 리포트 |
| 연장 | 최대 2회, 1회에 7일 | 리포트 (`ExtendDueDate`) |
| 대출 불가 조건 | 연체자 목록에 있음, 미반납 도서 있음, 권수 초과, 도서가 대출 중·분실·대출불가 | 리포트 + 도서 상태 |
| 반납 | 대출 중 목록에서 삭제, 기한을 넘겼으면 연체자 목록에 추가 | 리포트 (트리거) |
| 대출 기간 | 14일 | 기본값 |
| 연체 벌칙 | 연체한 일수만큼 대출 정지. `latemembers.PenaltyDueDate`는 다시 빌릴 수 있는 날(반납일 + 연체 일수) | 기본값 |
| 연장 불가 | 그 책이 이미 연체, 대출 정지 중, 연장 2회 다 씀 | 리포트 + 기본값 |

2단계-가에서 구현한 저장 프로그램 (`03_routines.sql`): `CheckCanBorrow` 함수, `ExtendLoan`·`RefreshOverdue`·`UpdateMemberInfo` 프로시저, `trg_borrowedbooks_after_delete` 반납 트리거. 리포트의 `ExtendDueDate` 함수는 데이터를 바꾸므로 프로시저 `ExtendLoan`으로 옮겼다.
2단계-나에서 추가: `CheckBookStock` 함수(같은 도서의 대출 가능 권수), `TopBorrowedBooks` 프로시저(최근 N개월 최다 대출), `trg_books_after_insert` 트리거(같은 도서가 등록되면 대기 중 희망 도서를 구비 완료로 표시). "같은 도서"는 `SameBook` 함수가 정한다: 도서명이 같고(띄어쓰기 무시) 양쪽에 저자가 있으면 저자도 같아야 한다. 리포트의 희망 도서 트리거는 신청 행을 지웠지만, 신청자가 결과를 볼 수 있도록 상태(`REQUESTED`·`ACQUIRED`·`REJECTED`)를 바꾸는 방식으로 고쳤다.

## 5. 화면

### 이용자 사이트 (`web/user/`)

도서관 홈페이지 형태. 검색이 중심이고 누구나 편하게 읽을 수 있게 한다.

| 화면 | 기능 | 주요 테이블 | 단계 |
|---|---|---|---|
| 홈 | 검색창, 시설 예약 바로가기, 사서 추천, 인기 도서, 장르 바로가기, 다가오는 행사 | `books`, `recommendedbooks`, `events` | 1, 2, 4 |
| 로그인 | 회원 ID 또는 직원 번호로 로그인 | `members`, `employees` | 1 |
| 자주 묻는 질문 | 별도 페이지가 아닌, 모든 화면 오른쪽 가장자리 'FAQ' 탭으로 여는 옆 패널. 대출 한도·기간, 연장, 연체, 자료 상태 4개 | | 1 |
| 도서 검색 | 제목·저자·출판사 부분 검색, 장르 필터, 대출 가능 여부 | `books`, `bookgenres`, `borrowedbooks`, `unborrowablebooks`, `lostbooks` | 1 |
| 내 서재 | 대출 중인 책, 반납 예정일, 연장, 대출 정지 상태, 지난 대출 | `borrowedbooks`, `latemembers`, `loanhistory` | 2 |
| 희망 도서 | 신청, 내 신청 목록 | `desiredbooks` | 2 |
| 시설 예약 | 내 예약(취소·이용 종료), 열람실 좌석 배치도, 팀룸 시간표, 미디어 자료와 감상 좌석(자동 배정) | `availablerooms`, `occupiedrooms`, `roomreservation`, `teamroom`, `teamroomreservation`, `media`, `mediareservation`, `mediauseseat`, `mediaseatreservation` | 3 |
| 행사 | 예정 행사(상태·신청 수·마감), 회원 신청·취소(행사 전날까지), 내 신청 | `events`, `eventtypes`, `eventapplications` | 4(가) |
| 분실물 | 보관 중인 습득물 조회(종류·장소 검색) | `lostitems` | 4(가) |

### 직원 사이트 (`web/staff/`)

업무용 관리 화면. 왼쪽 메뉴와 표·입력 폼이 중심이다.

| 화면 | 기능 | 주요 테이블 | 단계 |
|---|---|---|---|
| 대출·반납 데스크 | 회원과 도서를 지정해 대출, 반납 처리 | `borrowedbooks`, `latemembers`, `loanhistory` | 2 |
| 도서 관리 | 검색, 등록, 수정, 분실·대출불가 처리, 기증, 추천 | `books`, `bookgenres`, `bookclassification`, `lostbooks`, `unborrowablebooks`, `donatedbooks`, `recommendedbooks` | 1(검색·등록), 2 |
| 회원 관리 | 등록, 수정, 연체자, 미반납 도서 | `members`, `latemembers`, `unreturnedbooks` | 2 |
| 희망 도서 처리 | 신청 목록(대기·구비·반려), 구비 등록, 반려(사유 필수) | `desiredbooks` | 2 |
| 시설 예약 | 열람실 이용 현황, 날짜별 예약 현황과 취소·이용 종료 | 시설 예약 테이블 전체 | 3(가) |
| 시설 관리 | 시설(담당 직원, 열람실 좌석 수)·팀룸(정원, 예약 가능)·미디어 자료·감상 좌석 등록·수정. 남은 예약과 어긋나는 변경은 거부 | `libraryfacilities`, `availablerooms`, `teamroom`, `media`, `mediauseseat`, `employees` | 3(나) |
| 행사 관리 | 행사·유형 등록·수정, 신청자 없는 행사 삭제, 신청자 보기·취소 | `events`, `eventtypes`, `eventapplications` | 4(가) |
| 직원 관리 | 인사 권한 부서 전용. 직원(연봉, 올해 휴가 일수, 휴가 중)·부서 등록·수정, 휴가 사용 내역 등록·삭제(기간 겹침 거부) | `employees`, `departments`, `employeevacationusage` | 4(나) |
| 요원·봉사자 | 인사 권한 부서 전용. 사회복무요원(담당 직원, 하루 근무, 복무 기간·상태)·자원봉사자(담당 직원, 누적 시간) 등록·수정, 봉사 활동 기록 추가·삭제 | `publicserviceworkers`, `volunteer`, `volunteeractivities` | 4(나) |
| 분실물 관리 | 습득물 등록, 반환·처분 처리, 보관 30일 경과 표시 | `lostitems` | 4(가) |

### 화면 구현 방식

- 화면 문구는 한자어 중심으로 짧게 쓴다 (예: "대출 가능 도서 16권", "미등록 ID입니다."). 보조 안내는 본문 대신 옆 패널에 둔다.
- 뜻이 둘로 읽히는 낱말은 피한다. 책 제목은 "서명"(signature로 읽힘) 대신 "도서명". 입력란은 placeholder 만 두지 말고 보이는 이름표를 단다.
- HTML, CSS, 자바스크립트만 쓴다. 빌드 도구와 프레임워크는 쓰지 않는다.
- 화면 하나가 HTML 파일 하나와 자바스크립트 파일 하나다.
- 서버 요청은 `web/common/api.js` 한 곳을 거친다.
- 두 사이트는 색, 글꼴, 배치를 따로 가진다. 같이 쓰는 것은 `api.js`뿐이다.

## 6. API 규칙

- 요청과 응답은 JSON, UTF-8.
- 조회는 `GET`, 등록은 `POST`, 수정은 `PUT`, 삭제는 `DELETE`.
- 성공하면 데이터 그대로 답한다. 실패하면 아래 형태로 답한다.

```json
{ "error": { "code": "LOAN_LIMIT", "message": "대출 가능 권수(5권)를 넘었습니다." } }
```

| 상황 | HTTP 상태 |
|---|---|
| 입력값이 잘못됨 | 400 |
| 대상이 없음 | 404 |
| 업무 규칙 위반 (대출 정지, 시간 겹침 등) | 409 |
| 예상하지 못한 오류 | 500 (자세한 내용은 자바 콘솔에만 남김) |

1단계의 첫 API는 다음 세 개다.

| 주소 | 설명 |
|---|---|
| `GET /api/user/books?q=검색어&genre=장르ID` | 이용자 도서 검색 |
| `GET /api/staff/books?q=검색어` | 직원 도서 검색 |
| `POST /api/staff/books` | 도서 등록 |

2단계-가에서 추가한 API (자세한 표는 `plans/2026-12-04-phase2a-loans-members.md`):

| 주소 | 권한 | 설명 |
|---|---|---|
| `GET /api/user/my`, `POST /api/user/my/renew` | 회원 | 내 서재, 내 책 연장 |
| `POST /api/staff/loans`, `/returns`, `/renewals` | 직원 | 대출, 반납, 연장 |
| `GET /api/staff/overdue` | 직원 | 연체 목록 |
| `GET·POST /api/staff/members`, `GET·PUT /api/staff/member` | 직원 | 회원 목록·등록, 상세·수정 |

2단계-나에서 추가한 API (자세한 표는 `plans/2026-12-08-phase2b-books-requests.md`):

| 주소 | 권한 | 설명 |
|---|---|---|
| `GET /api/user/recommendations`, `/popular` | 누구나 | 사서 추천, 최근 3개월 인기 도서 |
| `GET·POST /api/user/my/requests` | 회원 | 내 희망 도서 목록·신청 |
| `GET·PUT /api/staff/book`, `POST /api/staff/book/status` | 직원 | 도서 상세·수정, 상태 변경 |
| `GET·POST /api/staff/recommendations`, `DELETE /api/staff/recommendation` | 직원 | 추천 목록·등록, 해제 |
| `GET /api/staff/requests`, `POST /api/staff/requests/reject` | 직원 | 희망 도서 목록, 반려 |

3단계-가에서 추가한 API (자세한 표는 `plans/2026-12-08-phase3-facility-reservations.md`):

| 주소 | 권한 | 설명 |
|---|---|---|
| `GET /api/user/reservation-rules`, `/rooms`, `/rooms/seats`, `/teamrooms`, `/media`, `/media/slots` | 누구나 | 예약 규칙, 열람실·좌석, 팀룸 시간표, 미디어 자료·시간대 |
| `GET /api/user/my/reservations`, `POST /api/user/reservations/seat·teamroom·media·cancel` | 회원 | 내 예약, 예약, 취소·이용 종료 |
| `GET /api/staff/rooms`, `/reservations?date=`, `POST /api/staff/reservations/cancel` | 직원 | 열람실 현황, 날짜별 예약, 취소·이용 종료 |

3단계-나에서 추가한 API:

| 주소 | 권한 | 설명 |
|---|---|---|
| `GET /api/staff/facility-admin` | 직원 | 시설·팀룸·미디어 자료·감상 좌석, 직원, 미디어 유형 목록 |
| `POST`·`PUT /api/staff/facilities`, `/teamrooms`, `/media`, `/media-seats` | 직원 | 등록(201)·수정 |

4단계-가에서 추가한 API (자세한 표는 `plans/2026-12-08-phase4-operations.md`):

| 주소 | 권한 | 설명 |
|---|---|---|
| `GET /api/user/events`, `/lost-items?q=` | 누구나 | 예정 행사, 보관 중인 습득물 |
| `GET /api/user/my/events`, `POST /api/user/events/apply·cancel` | 회원 | 내 신청, 신청(201)·취소 |
| `GET /api/staff/event-admin`, `POST`·`PUT /api/staff/event-types`·`/events`, `DELETE /api/staff/event?id=` | 직원 | 유형·행사 목록, 등록·수정·삭제 |
| `GET /api/staff/event/applicants?id=`, `POST /api/staff/event/applicants/cancel` | 직원 | 신청자, 신청 취소 |
| `GET /api/staff/lost-items?status=&q=`, `POST`·`PUT /api/staff/lost-items` | 직원 | 습득물 목록, 등록, 수정·처리 |
| `GET /api/staff/hr/staff`, `POST`·`PUT /api/staff/hr/departments`·`/hr/employees` | 인사 권한 | 부서·직원 목록, 등록·수정 (본인 부서 변경은 409 `SELF_DEPARTMENT`) |
| `GET /api/staff/hr/vacations?employee=`, `POST /api/staff/hr/vacations`, `DELETE /api/staff/hr/vacation?id=` | 인사 권한 | 휴가 목록, 등록(겹치면 409 `VACATION_OVERLAP`), 삭제 |
| `GET /api/staff/hr/workers`, `POST`·`PUT /api/staff/hr/workers`·`/hr/volunteers` | 인사 권한 | 담당 직원 후보·요원·봉사자, 등록·수정 |
| `GET`·`POST /api/staff/hr/volunteer/activities`, `DELETE /api/staff/hr/volunteer/activity?id=` | 인사 권한 | 봉사 활동 기록 (하루 한 건, 409 `ACTIVITY_EXISTS`) |

나머지 API는 각 단계의 세부 계획에서 정한다.

## 7. 오류 처리

- DAO는 `SQLException`을 `DataAccessException`(실행 예외)으로 감싸 던진다.
- 서비스는 업무 규칙 위반을 `RuleViolation`으로 던진다. 코드와 한국어 메시지를 가진다.
- 연결부는 예외 종류에 따라 위 표의 상태 코드와 JSON으로 바꾼다.
- 화면은 `error.message`를 그대로 보여 준다.
- DB 연결은 `try-with-resources`로 닫는다. 여러 SQL이 한 묶음이면 트랜잭션으로 처리하고 실패하면 되돌린다.

## 8. 테스트와 확인

- DAO와 서비스: JUnit으로 `library_system_test`에 실제로 실행한다. 테스트마다 정해진 데이터로 시작한다.
- 연결부: 임의 포트로 띄워 실제 HTTP 요청으로 확인한다.
- 화면: 단계가 끝날 때마다 브라우저에서 직접 눌러 보고 MySQL 내용과 맞는지 확인한다.
- `db.properties`가 없거나 비밀번호가 비어 있으면 DB 테스트는 건너뛰고 그 사실을 출력한다.

## 9. 단계

| 단계 | 내용 | 완료 기준 |
|---|---|---|
| 0. 정리와 기반 | 폴더 구성, 설정 분리, 기존 DB 점검, 스키마 복원, 샘플 데이터, 기존 3개 기능을 DAO로 이전 | 터미널에서 검색·등록·반납이 샘플 데이터로 동작하고 테스트 통과 |
| 1. 연결부와 뼈대 | 연결부, 두 사이트의 레이아웃, 도서 검색과 등록 연결 | 브라우저 검색 결과가 MySQL 내용과 일치 |
| 2. 도서·대출·회원 | 대출·반납·연장, 연체, 회원 관리, 희망·추천·기증, 스키마 보완, 함수·프로시저·트리거 | 이용자의 대출부터 직원의 반납 처리까지 DB에 반영 |
| 3. 시설 예약 | 열람실, 팀룸, 미디어 예약과 관리 | 겹치는 시간 예약이 거절됨 |
| 4. 운영 관리 | 행사, 인사, 분실물 | 31개 테이블이 모두 화면에서 조회·수정됨 |
| 5. 마무리 | README, 실행 방법, 전체 점검 | 처음 보는 사람이 README만으로 실행 가능 |

단계마다 세부 계획을 따로 쓰고, 끝나면 멈춰서 확인한 뒤 다음 단계로 간다.

0~5단계 모두 2026-12-08까지 끝났다. 단계별 계획과 결과는 `docs/superpowers/plans/`, 실행 방법은 저장소 루트의 `README.md`.

## 10. 폴더

```
library-system/
├─ original/        제출 당시 파일 4개 (수정하지 않음)
├─ sql/             01_schema.sql, 02_improvements.sql, 03_routines.sql, 04_seed.sql
├─ backend/
│  ├─ pom.xml
│  ├─ db.properties.example
│  └─ src/
│     ├─ main/java/library/{db,model,dao,service,web,tools}/
│     └─ test/java/library/
├─ web/
│  ├─ common/       api.js
│  ├─ user/         이용자 사이트
│  └─ staff/        직원 사이트
└─ docs/
```

## 11. 하지 않는 것

- 비밀번호, 외부 공개 (권한은 회원/직원 두 가지만 구분한다)
- Spring 같은 프레임워크, 배포
- 연체료 같은 금액 계산과 결제
- 수업 때 만든 `librarydb` 변경

## 12. 실행 환경

- Java 22 (컴파일 대상은 17), MySQL 8.0, Maven 3.9.16
- 의존성: MySQL Connector/J 9.7.0, Gson 2.15.0, JUnit 6.1.3(테스트)
