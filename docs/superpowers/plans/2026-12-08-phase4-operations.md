# 4단계: 운영 관리 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 직원이 행사·분실물·인사를 화면에서 관리하고, 회원이 행사를 보고 신청하며 습득물을 조회한다. 끝나면 31개 원본 표가 모두 화면에서 조회·수정된다.

**Architecture:** 2·3단계와 같다(JDBC DAO → 서비스 → JDK HttpServer API → 정적 HTML·JS). 날짜 규칙은 서비스가 `Clock`으로 판단하고, 행사 정원은 서비스(행 잠금)와 트리거가 함께 지킨다.

**Tech Stack:** MySQL 8.0, JDBC, Gson, 기존 웹 연결부

설계 문서: `docs/superpowers/specs/2026-12-04-library-system-design.md`

단계를 둘로 나눈다. 가를 마치면 멈춰서 확인한다.

- **4단계-가 (이번):** 행사(유형·행사·회원 신청), 분실물. 이용자 "행사"·"분실물" 화면, 홈 "다가오는 행사", 직원 "행사 관리"·"분실물 관리" 화면
- **4단계-나:** 인사 관리(직원·부서·휴가·사회복무요원·자원봉사자·담당 배정)

---

## 리포트·원본 확인 (2026-12-08)

- 리포트 1.2: "직원 - 행사, 도서관 시설 및 비정규직 직원 관리". 2.3: 3.1.1 직원 정보(ID, 이름, 연봉, 부서), 3.1.2 휴가 사용 내역, 3.2.1 행사 담당, 3.2.3 비정규직 담당(사회복무요원, 자원봉사자). 분실물은 리포트에 없고 표만 있다.
- 원본 DB(`librarydb.sql`)의 9개 표(`events`, `eventtypes`, `employees`, `departments`, `employeevacationusage`, `publicserviceworkers`, `volunteer`, `managers`, `lostitems`)는 모두 비어 있다. 관련 저장 프로그램도 없다.
- 표 구조의 문제 (4단계-가 범위):
  - `events`에 장소·시작 시각이 없어 이용자에게 알릴 수 없다. 회원이 신청할 표가 없어 `NumberOfPeople`(정원)과 `RegistrationPeriod`(접수 기간)가 쓰이지 않는다.
  - `RegistrationPeriod`·`HoldingPeriod`가 기간이 아니라 날짜 하나(`date`)다.
  - `lostitems`에 처리 상태가 없어 "습득물 처리"를 기록할 수 없다.

## 열 해석

| 열 | 뜻 |
|---|---|
| `events.Schedule` | 행사 날짜 |
| `events.RegistrationPeriod` | 접수 마감일. 비우면 행사 날짜까지 접수 |
| `events.NumberOfPeople` | 정원. 비우면 제한 없음 |
| `eventtypes.ParticipationCondition` | 참가 조건(글). 안내로만 보여 준다 |
| `eventtypes.HoldingPeriod` | 유형 운영 기한. 이 날짜 뒤의 행사는 이 유형으로 등록할 수 없다. 비우면 제한 없음 |

## 스키마 보완 (`sql/02_improvements.sql`, 4단계-가)

| 변경 | 이유 |
|---|---|
| `events`: `EventID` 자동 증가, `StartTime`(time), `Location` 추가, 접수 마감 ≤ 행사 날짜 검사 | 안내에 필요한 정보, 번호 자동 |
| `eventapplications` 새 표: `ApplicationID` 자동 증가 기본키, `EventID`(→ `events`), `MemberID`(→ `members`), `AppliedAt` datetime, 고유 (`EventID`, `MemberID`) | 회원 신청. 정원·접수 기간이 뜻을 갖는다 |
| `lostitems`: `LostItemID` 자동 증가, `Status`(`KEPT`·`RETURNED`·`DISPOSED`, 기본 `KEPT`), `ProcessedDate`, `Note` 추가 | 반환·처분(폐기·경찰서 이관) 처리 기록 |

`eventtypes.EventTypeID`는 `events`의 외래키가 걸려 있어 자동 증가로 바꿀 수 없으므로 3단계-나처럼 `MAX + 1`로 매긴다.

## 저장 프로그램 (`sql/03_routines.sql`에 추가)

- `trg_eventapplications_before_insert`: 정원이 찼으면 `SIGNAL SQLSTATE '45000'`으로 거부. 서비스가 행사 행을 잠그고 먼저 검사해 친절한 메시지를 주고, 트리거는 SQL로 직접 넣는 경우까지 막는 안전장치다.

## 규칙

오늘 = `Clock` 기준 날짜. 신청 마감일 = 접수 마감일, 없으면 행사 날짜.

| 상태 | 조건 |
|---|---|
| 접수 중 `OPEN` | 오늘 ≤ 신청 마감일, 자리 있음 |
| 정원 마감 `FULL` | 오늘 ≤ 신청 마감일, 신청 수 ≥ 정원 |
| 접수 마감 `CLOSED` | 신청 마감일 < 오늘 ≤ 행사 날짜 |
| 종료 `ENDED` | 행사 날짜 < 오늘 |

- 회원 신청: 접수 중일 때만(`NOT_OPEN`, `FULL`), 행사당 한 번(`ALREADY_APPLIED`).
- 회원 취소: 본인 신청, 행사 전날까지(`TOO_LATE`). 직원은 언제든 취소할 수 있다.
- 직원 행사 등록·수정: 이름·유형·날짜 필수, 접수 마감 ≤ 행사 날짜(`INVALID_INPUT`), 유형 운영 기한 뒤 날짜 불가(`TYPE_EXPIRED`), 정원 1~500이고 지금 신청 수보다 작게 못 줄임(`CAPACITY_BELOW_APPLIED`).
- 직원 행사 삭제: 신청자가 없을 때만(`HAS_APPLICANTS`).
- 유형 등록·수정: 이름 필수. 운영 기한을 앞당겨 이미 있는 행사가 기한 뒤가 되면 거부(`TYPE_EXPIRED`).
- 분실물: 종류·습득 장소 필수, 습득일 기본 오늘(미래 불가). 상태 이름은 보관 중·반환·처분(폐기·경찰서 이관). 처리: 반환·처분 → 처리일 = 오늘, 보관 중으로 되돌리면 처리일·메모를 지운다. 이용자에게는 보관 중인 것만 종류·장소·습득일을 보여 준다(본인 확인은 안내데스크). 직원 목록에는 습득 30일이 지난 보관품을 표시한다.

## API

| 요청 | 권한 | 내용 |
|---|---|---|
| `GET /api/user/events` | 누구나 | 종료되지 않은 행사(날짜순), 상태·신청 수·정원·신청 마감일 |
| `GET /api/user/my/events` | 회원 | 내 신청(지난 행사 포함 최근 순) |
| `POST /api/user/events/apply`, `/events/cancel` `{eventId}` | 회원 | 신청(201), 취소 |
| `GET /api/user/lost-items?q=` | 누구나 | 보관 중인 습득물 |
| `GET /api/staff/event-admin` | 직원 | 유형 목록, 행사 목록(지난 행사 포함, 신청 수) |
| `POST`·`PUT /api/staff/event-types`, `/events`, `DELETE /api/staff/event?id=` | 직원 | 등록·수정·삭제 |
| `GET /api/staff/event/applicants?id=`, `POST /api/staff/event/applicants/cancel` `{eventId, memberId}` | 직원 | 신청자 목록, 신청 취소 |
| `GET /api/staff/lost-items?status=&q=`, `POST`·`PUT /api/staff/lost-items` | 직원 | 목록, 등록, 수정·처리 |

## 화면

- 이용자 주 메뉴: 자료 검색 · 시설 예약 · 행사 · 분실물 · 내 서재.
- `events.html`: 내 신청(로그인 시), 행사 카드(유형, 이름, 날짜·시각·장소, 참가 조건, 신청 수/정원, 신청 마감, 상태 배지, 신청·취소 단추).
- `lost.html`: 검색창, 보관 중인 습득물 표(습득일, 종류, 습득 장소), 수령 안내.
- 홈: "다가오는 행사" 3건.
- 직원 사이드바에 "운영" 묶음: 행사 관리, 분실물 관리.
- `events.html`(직원): 탭(행사, 유형), 행사 표(날짜, 이름·유형, 신청/정원, 상태, 수정·신청자·삭제), 등록·수정 대화상자, 신청자 대화상자(취소).
- `lost.html`(직원): 상태 필터(보관 중, 반환, 폐기, 전체), 검색, 등록, 처리 대화상자(상태, 메모).

## 테스트

- `EventServiceTest`: 상태 계산 4가지, 신청·중복·정원·마감, 취소 시한, 직원 취소, 등록 검사(마감일, 운영 기한, 정원 축소), 신청자 있는 행사 삭제 거부, 유형 기한 앞당기기 거부, 트리거가 직접 넣은 초과 신청을 거부.
- `LostItemServiceTest`: 등록 기본값, 미래 습득일 거부, 반환·폐기·되돌리기, 이용자 목록은 보관 중만, 30일 경과 표시.
- `SchemaInstallerTest`: 표 33개, 새 열·자동 증가·트리거.
- `WebServerTest`: 회원 신청·취소, 직원 등록·신청자 조회, 분실물 공개 목록, 권한.

## 결과: 4단계-가 (2026-12-08 완료)

- 위 설계대로 구현. 새 파일: `EventDao`, `LostItemDao`, `Jdbc`(DAO 공통 도우미), `EventService`, `LostItemService`, `Input`(입력 검사 공통, `FacilityService`도 사용), 모델 `Event`·`EventType`·`EventApplicant`·`LostItem`. 이용자 `events.html`·`lost.html`, 직원 `events.html`·`lost.html`, 직원 대화상자 입력 칸 공통 `form-fields.js`(시설 관리도 사용).
- 표 33개(원본 31 + `loanhistory` + `eventapplications`). 테스트 193개 통과 (`EventServiceTest` 11, `LostItemServiceTest` 5, `SchemaInstallerTest` +1, `WebServerTest` +2).
- 화면 확인: 회원 신청 → 내 신청·신청 수 반영, 정원 마감 행사는 "신청 완료"·취소만, 홈 "다가오는 행사" 3건, 습득물 검색은 보관 중만. 직원 신청자 보기, 정원을 신청자 수 아래로 줄이면 "신청자(3명)보다 정원을 적게 할 수 없습니다."로 막힘, 30일 경과 표시.
- 화면 조정: 직원 행사 표의 삭제는 수정 대화상자 안으로(표가 좁아지지 않게), 올해 날짜는 연도 생략.
- 사용 중인 `library_system`에는 초기화 없이 4단계-가 스키마·트리거·샘플 데이터만 더했다(시험 예약 보존).

## 4단계-나: 인사 관리 설계 (2026-12-08)

사용자 결정 (2026-12-08):
- 인사 관리(연봉 포함)는 **행정지원과만** 쓴다. 다른 직원은 메뉴가 보이지 않고 API도 403(`HR_ONLY`)으로 거부한다.
- 사회복무요원 담당 직원은 `publicserviceworkers.EmployeeID` 한 열로 합치고 `managers` 표는 지운다(자원봉사자의 `Manager`와 같은 방식).

### 표 문제와 보완 (`sql/02_improvements.sql`)

| 표 | 문제 | 보완 |
|---|---|---|
| `departments` | 인사 권한을 판단할 근거가 없다 | `HRAccess`(기본 0) 추가. 부서 이름이 바뀌어도 권한은 그대로. 화면에서는 바꾸지 않는다 |
| `employees` | 연봉 음수 가능 | `Salary >= 0` 검사 |
| `employeevacationusage` | 기본키 없음 → 한 건을 가리켜 지울 수 없다. 기간·일수가 어긋날 수 있다 | `VacationID` 자동 증가 기본키, 직원·시작일·종료일 필수, 종료일 ≥ 시작일, 일수 = 종료일 − 시작일 + 1 검사 |
| `managers` | `publicserviceworkers.EmployeeID`와 같은 사실을 두 번 적는다 | 삭제 |
| `publicserviceworkers` | `EmployeeID` 외래키 없음, `Department`는 담당 직원 부서와 중복된 글자, 복무 기간이 날짜 하나 | `EmployeeID` 필수·외래키, `Department` 삭제(담당 직원 부서로 보여 줌), `ServiceStartDate`(소집일) 추가, `ServicePeriod` = 소집 해제일, 소집일 ≤ 해제일 검사, `WorkerID` 자동 증가 |
| `volunteer` | 봉사자 한 명에 봉사일·인정 시간이 한 개뿐 | 사람 표로 남기고 `VolunteerDate`·`RecognizedHours`·`Department` 삭제, `Manager` 필수, `WorkerID` 자동 증가 |
| `volunteeractivities` (새 표) | — | `ActivityID` 자동 증가, `WorkerID`(→ `volunteer`), `ActivityDate`, `RecognizedHours`(time, 원본 열 이름 유지), `Description`, 고유 (`WorkerID`, `ActivityDate`), 인정 시간 > 0 검사 |

표 수는 33개 그대로(`managers` −1, `volunteeractivities` +1).

### 열 해석

| 열 | 뜻 |
|---|---|
| `employees.Salary` | 연봉(원) |
| `employeevacationusage.VacationDays` | 휴가 일수 = 기간의 달력 날수(주말 포함, 도서관은 주말에도 연다) |
| `publicserviceworkers.WorkingHours` | 하루 근무 시간(길이). `time` 값 08:00 = 8시간 |
| `volunteeractivities.RecognizedHours` | 그날 인정 시간(길이) |

### 저장 프로그램 (`sql/03_routines.sql`)

- `trg_vacation_before_insert`: 같은 직원의 휴가 기간이 겹치면 거부. 서비스가 직원 행을 잠그고 먼저 검사하고, 트리거는 SQL로 직접 넣는 경우까지 막는다.

### 규칙

- 권한: 요청마다 로그인한 직원의 부서 `HRAccess`를 DB에서 다시 본다. 로그인 정보(`/api/auth/me`)의 `hr`은 메뉴 표시용.
- 본인 부서는 바꿀 수 없다(스스로 인사 권한을 잃지 않게).
- 직원 번호는 `MAX + 1`(다른 표가 외래키로 가리킴). 연봉 1원 ~ 99,999,999원.
- 휴가: 한 번에 30일까지, 같은 직원의 기간이 겹치면 거부. 지난 기간도 기록할 수 있고(사용 내역), 잘못 넣은 기록은 지울 수 있다. 상태 = 예정 / 사용 중 / 사용 완료.
- 사회복무요원: 하루 근무 1~8시간(30분 단위), 상태 = 복무 예정 / 복무 중 / 소집 해제. 지우지 않는다.
- 자원봉사 활동: 오늘이나 그 전 날짜, 0.5~8시간(30분 단위), 한 사람 하루 한 건. 잘못 넣은 기록은 지울 수 있다.
- 담당 직원은 있는 직원이어야 한다.

### 화면 (직원 사이트, 왼쪽 메뉴 "인사" 묶음 — 행정지원과에만 보임)

- **직원 관리** (`hr.html`): 탭 직원(번호·이름·부서·연봉·올해 휴가 일수·휴가 중 표시, 등록·수정) · 휴가(직원별 보기, 등록·삭제) · 부서(이름·위치·인원·인사 권한 표시, 등록·수정).
- **요원·봉사자** (`workers.html`): 탭 사회복무요원(등록·수정) · 자원봉사자(누적 시간·활동 수·최근 활동일, 등록·수정, 활동 기록 대화상자에서 추가·삭제).

### API (`/api/staff/hr/...`, 모두 인사 권한 필요)

| 방법 | 주소 | 하는 일 |
|---|---|---|
| GET | `/hr/staff` | 부서·직원 목록 |
| POST·PUT | `/hr/departments`, `/hr/employees` | 등록·수정 |
| GET | `/hr/vacations?employee=` | 휴가 목록(시작일 늦은 순) |
| POST | `/hr/vacations` | 휴가 등록 |
| DELETE | `/hr/vacation?id=` | 휴가 기록 삭제 |
| GET | `/hr/workers` | 담당 직원 후보·사회복무요원·자원봉사자 |
| POST·PUT | `/hr/workers`, `/hr/volunteers` | 등록·수정 |
| GET | `/hr/volunteer/activities?id=` | 활동 기록 |
| POST | `/hr/volunteer/activities` | 활동 추가 |
| DELETE | `/hr/volunteer/activity?id=` | 활동 삭제 |

### 하지 않는 것

- 퇴직 처리(직원을 지우면 대출·추천·시설 담당 기록이 깨진다. 재직 상태 열이 필요해 범위 밖).
- 연차 한도(원본에 열이 없다). 올해 사용 일수만 보여 준다.

## 결과: 4단계-나 (2026-12-08 완료)

- 위 설계대로 구현. 새 파일: `HrDao`, `WorkerDao`, `HrService`, `WorkerService`, 모델 `Department`·`EmployeeInfo`·`Vacation`·`PublicServiceWorker`·`Volunteer`·`VolunteerActivity`. 직원 `hr.html`·`workers.html`. 연락처 검사는 `Input.phone`으로 옮겨 회원 관리와 같이 쓴다.
- 로그인 정보(`Identity`)에 `hr` 추가. 직원 사이트 왼쪽 메뉴 "인사" 묶음은 `hr`일 때만 보이고, `HR_ONLY`(403)는 로그인 화면으로 보내지 않고 화면 안내로 보여 준다.
- MySQL은 외래키가 걸린 열을 NOT NULL로 바꾸지 못해 `employeevacationusage`·`volunteer`는 외래키를 뺐다가 다시 걸었다.
- 표 33개 그대로(`managers` −1, `volunteeractivities` +1). 테스트 207개 통과: `HrServiceTest` 7, `WorkerServiceTest` 5, `SchemaInstallerTest` +1, `WebServerTest` +1(기존 직원 수 검사 2명 → 3명). 샘플 연봉은 연 단위로 고쳤다(예: 38,400,000원).
- 화면 확인: 1001(열람봉사과)은 인사 메뉴가 없고 주소로 들어가면 "인사 권한 부서(행정지원과) 전용 화면입니다.". 1005(행정지원과)는 직원 5명·오늘 휴가 1명, 휴가 겹침 거부, 본인 부서 변경 거부, 요원 상태(복무 중·소집 해제), 봉사 활동 추가·같은 날 거부. 시험으로 넣은 휴가·활동 기록은 지웠다.
- 화면 조정: 요원·봉사자 표는 좁은 창에서 상태 열이 밀려나 연락처를 이름 아래, 부서를 담당 직원 아래로 옮겼다.
- 사용 중인 `library_system`에는 초기화 없이 4단계-나 스키마·트리거·샘플만 더했다(HR 표가 비어 있을 때만 실행하도록 막음).
- 모든 표가 코드에서 쓰인다(지운 `managers` 제외). 4단계 완료 기준 충족.
