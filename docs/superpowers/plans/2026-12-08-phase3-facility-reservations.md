# 3단계: 시설 예약 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 회원이 열람실 좌석·팀룸·미디어(자료와 감상 좌석)를 시간 단위로 예약·취소하고, 직원이 날짜별 예약 현황과 열람실 이용 현황을 보며 취소·퇴실 처리한다.

**Architecture:** 2단계와 같다(JDBC DAO → 서비스 → JDK HttpServer API → 정적 HTML·JS). 예약 규칙과 겹침 검사는 서비스가, "이용 시간 종료 시 표 갱신"은 MySQL 프로시저·트리거가 맡는다. 현재 시각은 `Clock`으로 받아 테스트에서 고정한다.

**Tech Stack:** MySQL 8.0 저장 프로그램, JDBC, Gson(LocalDateTime 추가), 기존 웹 연결부

설계 문서: `docs/superpowers/specs/2026-12-04-library-system-design.md`

단계를 둘로 나눈다. 2단계처럼 가를 마치면 멈춰서 확인한다.

- **3단계-가 (이번):** 스키마 보완, 예약 서비스·API, 이용자 "시설 예약" 화면, 직원 "시설 예약 현황" 화면
- **3단계-나:** 직원의 시설 등록·수정(시설·열람실 좌석 수·팀룸 정원과 예약 가능 여부·미디어 자료·미디어 좌석), `libraryfacilities.ManagerID` 외래키와 담당 직원 표시

---

## 리포트·원본 확인 (2026-12-08)

- 리포트 2.3 "구현 트리거"에 "도서관 시설 이용시간 종료 시 테이블 업데이트"가 있으나 캡처·코드는 없다.
- 원본 DB(`librarydb.sql`)의 시설 관련 표 10개는 모두 비어 있고, 관련 함수·프로시저·트리거도 없다.
- 표 구조의 문제:
  - 예약 표 4개 모두 기본키가 (회원, 대상)이라 같은 회원이 같은 좌석·자료를 다시 예약할 수 없다.
  - `teamroomreservation`에 시작 시각이 없다(`ReservationDate` date, `EndTime`만 있음).
  - `mediaseatreservation`의 시각이 `time`이라 날짜를 알 수 없고, `MaterialRoomLocation`이 `mediauseseat`와 중복이다.
  - `availablerooms.RoomName`이 `libraryfacilities.FacilityName`과 중복이고, `SeatNumber`는 뜻이 없다(좌석은 1번부터 `TotalSeats`번까지).
  - `occupiedrooms`·`roomreservation`이 열람실을 이름 글자(`RoomName`, `RoomLocation`)로 가리킨다.

## 표의 역할

| 표 | 역할 |
|---|---|
| `libraryfacilities` | 시설 목록(이름, 위치, 담당 직원). 열람실도 시설 하나 |
| `availablerooms` | 열람실 정보: 총 좌석 수, 지금 빈 좌석 수 |
| `roomreservation` | 열람실 좌석 예약 (시간 단위) |
| `occupiedrooms` | 지금 이용 중인 좌석. 예약 시각이 되면 들어오고 끝나면 빠진다 |
| `teamroom` | 팀룸(정원, 예약 가능 여부) |
| `teamroomreservation` | 팀룸 예약 |
| `media` | 미디어 자료(DVD, 블루레이, 오디오북 등) |
| `mediauseseat` | 미디어 감상 좌석. 좌석마다 재생 가능한 유형이 있음 |
| `mediareservation` | 미디어 자료 예약 |
| `mediaseatreservation` | 미디어 자료 예약에 딸린 감상 좌석 예약 |

## 스키마 보완 (`sql/02_improvements.sql`, 3단계-가)

예약 표는 원본에 데이터가 없으므로 다시 만든다.

| 변경 | 이유 |
|---|---|
| `availablerooms`: `RoomName`, `SeatNumber` 삭제 | 이름은 `libraryfacilities`와 중복, 좌석 번호 열은 뜻이 없음 |
| `roomreservation` 다시 만들기: `ReservationID` 자동 증가 기본키, `MemberID`, `FacilityID`(→ `availablerooms`), `DeskNumber`(좌석 번호), `StartTime`, `EndTime` | 재예약 불가 기본키, 열람실을 이름 글자로 가리킴 |
| `occupiedrooms` 다시 만들기: 기본키 (`FacilityID`, `SeatNumber`), `MemberID`, `ReservationID`(→ `roomreservation`), `StartTime`, `EndTime` | 한 좌석에 한 사람만 이용하도록 기본키로 보장 |
| `teamroomreservation` 다시 만들기: `ReservationID` 기본키, `TeamRoomID`, `MemberID`, `ReservationDate`(예약한 날), `StartTime`, `EndTime`, `Headcount` | 시작 시각·인원 없음, 재예약 불가 기본키 |
| `mediareservation` 다시 만들기: `ReservationID` 기본키, `MemberID`, `MediaID`, `StartTime`, `EndTime` | 재예약 불가 기본키 |
| `mediaseatreservation` 다시 만들기: `ReservationID` 기본키, `MediaReservationID`(→ `mediareservation`, 고유), `MemberID`, `MediaRoomSeatNumber`, `StartTime`·`EndTime`(datetime) | 날짜 없는 `time`, 위치 중복 열 |

## 저장 프로그램 (`sql/03_routines.sql`에 추가)

| 이름 | 종류 | 하는 일 | 리포트 대응 |
|---|---|---|---|
| `RefreshSeats(p_now)` | 프로시저 | 끝난 이용(`EndTime <= p_now`)을 `occupiedrooms`에서 지우고, 시작된 예약을 `occupiedrooms`에 넣는다 | 시설 이용 시간 종료 시 표 갱신 |
| `trg_occupiedrooms_after_insert` / `_after_delete` | 트리거 | `availablerooms.AvailableSeats`를 1 줄이고 / 늘린다 | 같은 항목 |

`p_now`는 자바가 넘긴다(테스트에서 시각 고정). 외래키 연쇄 삭제는 트리거를 부르지 않으므로 `occupiedrooms`는 항상 명시적으로 지운다.

## 업무 규칙 (`ReservationPolicy`)

| 규칙 | 열람실 좌석 | 팀룸 | 미디어 |
|---|---|---|---|
| 예약 가능 날짜 | 오늘·내일 | 오늘부터 7일 | 오늘부터 7일 |
| 이용 시간 | 1~4시간 | 1~3시간 | 1~2시간 |
| 공통 | 운영 09:00~22:00, 정시 시작, 이미 지난 시각(현재 시 이전) 시작 불가 | | |
| 대상 겹침 | 같은 좌석 겹침 불가 `SEAT_TAKEN` | 같은 방 겹침 불가 `ROOM_TAKEN` | 같은 자료 겹침 불가 `MEDIA_TAKEN` |
| 회원 제한 | 본인 좌석 예약끼리 겹침 불가 `TIME_OVERLAP` | 하루 1건 `DAILY_LIMIT` | 본인 미디어 예약끼리 겹침 불가 `TIME_OVERLAP` |
| 그 밖 | 좌석 번호 1~총 좌석 | 인원 2명~정원, 예약 불가로 둔 방 거절 `ROOM_CLOSED` | 같은 유형 감상 좌석 중 빈 좌석 자동 배정, 없으면 `NO_SEAT` |

- 대출 정지 회원도 시설은 예약할 수 있다(리포트에 제한 없음).
- 취소: 시작 전이면 예약 삭제. 이용 중이면 "이용 종료"(종료 시각을 지금으로, 열람실은 좌석 반환). 끝난 예약은 `ALREADY_ENDED`. 회원은 자기 예약만(`NOT_MINE`), 직원은 모두.
- 동시 예약: 대상 행(좌석이면 열람실 행, 팀룸 행, 미디어 행)을 `SELECT … FOR UPDATE`로 잠근 뒤 겹침 검사와 저장을 한 트랜잭션으로.

## API (3단계-가)

| 주소 | 권한 | 설명 |
|---|---|---|
| `GET /api/user/rooms` | 누구나 | 열람실 목록과 지금 빈 좌석 |
| `GET /api/user/rooms/seats?facilityId=&start=&hours=` | 누구나 | 그 시간대에 예약된 좌석 번호 |
| `GET /api/user/teamrooms?date=` | 누구나 | 팀룸 목록과 그날 예약된 시간대(회원 정보 없음) |
| `GET /api/user/media?q=` | 누구나 | 미디어 자료 목록 |
| `GET /api/user/media/slots?mediaId=&date=` | 누구나 | 그 자료의 그날 예약 시간대 |
| `GET /api/user/my/reservations` | 회원 | 내 예약(지금 이후 + 최근 끝난 것) |
| `POST /api/user/reservations/seat` `{facilityId, seatNumber, start, hours}` | 회원 | 좌석 예약 (201) |
| `POST /api/user/reservations/teamroom` `{teamRoomId, start, hours, headcount}` | 회원 | 팀룸 예약 (201) |
| `POST /api/user/reservations/media` `{mediaId, start, hours}` | 회원 | 미디어 예약, 좌석 자동 배정 (201) |
| `POST /api/user/reservations/cancel` `{kind, id}` | 회원 | 취소 또는 이용 종료 |
| `GET /api/staff/reservations?date=` | 직원 | 그날 모든 예약(회원 포함) |
| `GET /api/staff/rooms` | 직원 | 열람실 이용 현황 |
| `POST /api/staff/reservations/cancel` `{kind, id}` | 직원 | 취소 또는 이용 종료 |

`start`는 `"2026-12-09T14:00"` 형식. `kind`는 `SEAT`, `TEAMROOM`, `MEDIA`.

## 화면 (3단계-가)

- 이용자 `reserve.html` "시설 예약" (상단 메뉴 추가):
  - 내 예약 목록(예정·이용 중, 취소·이용 종료 버튼). 로그인 전에는 로그인 안내.
  - 열람실 탭: 열람실 선택(지금 빈 좌석 표시) → 날짜·시작 시각·시간 → 좌석 배치도(예약된 좌석 회색) → 좌석 눌러 예약.
  - 팀룸 탭: 날짜 → 방별 시간표(09~22시, 예약된 칸 표시, 예약 불가 방 표시) → 빈 칸을 누르면 예약 창(시간·인원).
  - 미디어 탭: 자료 목록(유형·검색) → 자료 선택 → 날짜·시작·시간, 그 자료의 예약 시간대 표시 → 예약(좌석 자동 배정 안내).
- 직원 `facilities.html` "시설 예약" (왼쪽 메뉴 "시설" 묶음 추가):
  - 열람실 이용 현황 카드(빈 좌석/총 좌석).
  - 날짜 선택, 종류 필터(전체·열람실·팀룸·미디어), 예약 표(시간, 종류, 장소, 회원, 상태: 예정·이용 중·종료), 취소·이용 종료.

## 테스트

- `SchemaInstallerTest`: `RefreshSeats`, 트리거 2개, 다시 만든 표의 열
- `ReservationServiceTest` (시각 고정 `Clock`): 종류별 성공, 날짜·시간 범위 거절, 대상 겹침, 회원 겹침·하루 1건, 인원·예약 불가 방, 미디어 좌석 자동 배정과 좌석 부족, 취소·이용 종료·끝난 예약 거절·남의 예약 거절, `RefreshSeats`로 이용 중 좌석과 빈 좌석 수 갱신
- `WebServerTest`: 새 API 권한, 회원 예약→직원 현황→취소 흐름

## 결과: 3단계-가 (2026-12-08 완료)

- 전체 테스트 152개 통과. 새 테스트: `ReservationServiceTest` 10, `SchemaInstallerTest` +1, `WebServerTest` +1(`memberReservesAndStaffSeesAndCancels`).
- 추가 API: 위 표 외에 `GET /api/user/reservation-rules`(화면이 날짜·시간 선택지를 만들 때 쓰는 규칙).
- 브라우저 확인 (seed 데이터, 회원 M0001·직원 1001):
  - 열람실: 좌석 배치도에 이용 중 좌석(3·4·12번) 회색, 지금 시각 2시간 예약 → 즉시 "이용 중", 빈 좌석 21→20. "이용 종료" → 종료 시각이 지금으로, 빈 좌석 20→21.
  - 팀룸: 날짜별 시간표(예약 칸, 지난 시각, 예약 불가 방 빗금), 빈 칸 선택 → 시간·인원 → 예약, 같은 날 두 번째 예약은 "팀룸은 1인 1일 1건입니다." 거절.
  - 미디어: 자료 선택 → 날짜·시작·시간, 예약된 시간대 표시, 겹치는 시간 "이미 예약된 자료입니다." 거절, 예약 시 감상 좌석 자동 배정. 시작 전 예약 취소.
  - 직원 시설 예약: 열람실별 빈 좌석·이용률, 날짜 이동, 종류 필터, 다른 회원 예약 취소.
- 화면 보완: 탭 전환과 날짜 변경이 겹칠 때 먼저 보낸 요청의 응답이 나중 화면을 덮어쓰던 문제를 "마지막 요청만 그리기"로 고쳤다. 직원 예약 표는 좌석 번호가 글자 순(12번이 3번 앞)으로 정렬되던 것을 고쳤다.
- 확인 후 `SetupDb --reset`으로 seed 상태로 되돌렸다.
- 같은 날 사용자 지적으로 2단계 화면 문구 수정: "서명"이 "signature"로 읽혀 희망 도서 입력란이 도서 제목 칸으로 보이지 않았다. 화면 글자를 모두 "도서명"으로 바꾸고, 희망 도서 입력란에 보이는 이름표(도서명 *, 저자, 출판사)와 예시를 달았다.

### 3단계-가 이후 보완 (2026-12-08)

- **희망 도서의 "같은 도서" 기준에 저자 추가** (사용자 요청): 도서명이 같아도 저자가 다르면 다른 책으로 본다.
  - `03_routines.sql`에 `SameBook(제목1, 저자1, 제목2, 저자2)` 함수 추가: 도서명이 같고(띄어쓰기 무시), 양쪽 다 저자가 있으면 저자도 같아야 함. 한쪽에 저자가 없으면 도서명만 비교.
  - 이 함수를 소장 확인(`ALREADY_OWNED`), 중복 신청(`DUPLICATE_REQUEST`), 구비 트리거(`trg_books_after_insert`), 재고 함수 `CheckBookStock(도서명, 저자)`가 함께 쓴다. 직원 도서 상세의 재고도 "같은 도서(도서명·저자)" 기준.
  - 테스트 +3(`DesiredBookServiceTest`), `BookManagementTest` 재고 검사 보강.
- **홈 화면에 시설 예약 바로가기**: 열람실(지금 빈 좌석 수)·팀룸·미디어 카드, `reserve.html?tab=…`로 해당 탭을 바로 연다.
- **직원 예약 표 순서**: 같은 시각·종류 안에서 열람실 번호 → 좌석 번호 순(`SortKey`). 테스트 +1.
- 전체 테스트 156개 통과, 확인 후 seed 상태로 되돌림.

---

## 3단계-나: 시설 등록·수정 (2026-12-08 시작)

직원 사이트에 "시설 관리" 화면을 더한다. 삭제는 하지 않는다(예약 기록이 시설을 가리키므로). 팀룸은 "예약 가능"을 끄면 사실상 닫힌다.

### 스키마 (`02_improvements.sql`)

| 변경 | 이유 |
|---|---|
| `libraryfacilities.ManagerID` → `employees.EmployeeID` 외래키 (비워 둘 수 있음) | 리포트 설계대로 담당 직원을 직원 표에 묶는다 |

새 번호는 표마다 `MAX(번호) + 1`을 트랜잭션 안에서 매긴다. 원본 열이 자동 증가가 아니고, 다른 표의 외래키가 걸린 열이라 자동 증가로 바꿀 수 없다.

### 규칙 (`FacilityService`)

"남은 예약" = 아직 끝나지 않은 예약(이용 중 + 예정). 변경은 대상 행을 잠근 뒤 검사하므로 동시에 들어온 예약과 겹치지 않는다.

| 대상 | 입력 | 막는 경우 |
|---|---|---|
| 시설 | 이름(필수), 위치, 담당 직원, 열람실이면 좌석 수(1~300) | 없는 직원(`MANAGER_NOT_FOUND`), 줄인 좌석 번호 뒤에 남은 예약(`SEATS_RESERVED`), 열람실의 좌석 수 비움 |
| 팀룸 | 이름(필수), 정원(2~30), 예약 가능 | 정원보다 인원이 많은 남은 예약(`CAPACITY_RESERVED`). 예약 불가로 바꿔도 남은 예약은 유지 |
| 미디어 자료 | 유형·제목(필수), 감독·저자, 보관 위치. 등록일은 등록한 날 | 남은 예약이 있는데 유형 변경(`MEDIA_RESERVED`) |
| 감상 좌석 | 유형(필수), 위치. 번호는 자동 | 남은 예약이 있는데 유형 변경(`SEAT_RESERVED`) |

- 열람실 좌석 수를 바꾸면 빈 좌석 수 = 새 좌석 수 − 이용 중 좌석 수.
- 일반 시설에 좌석 수를 넣으면 열람실이 된다(`availablerooms` 행 추가). 열람실을 일반 시설로 되돌리지는 않는다.
- 목록마다 남은 예약 수를 보여 준다. 미디어 자료는 같은 유형 감상 좌석 수도 보여 주고, 0이면 "감상 좌석 없음"으로 표시한다.

### API (직원)

| 요청 | 내용 |
|---|---|
| `GET /api/staff/facility-admin` | 시설·팀룸·미디어 자료·감상 좌석 목록, 직원 목록, 미디어 유형 목록 |
| `POST`·`PUT /api/staff/facilities` | 시설 등록·수정 |
| `POST`·`PUT /api/staff/teamrooms` | 팀룸 등록·수정 |
| `POST`·`PUT /api/staff/media` | 미디어 자료 등록·수정 |
| `POST`·`PUT /api/staff/media-seats` | 감상 좌석 등록·수정 |

### 화면

- 사이드바 "시설" 묶음: 시설 예약, 시설 관리.
- `facility-admin.html`: 탭 4개(시설, 팀룸, 미디어 자료, 감상 좌석). 탭마다 표와 "등록" 단추, 줄마다 "수정". 등록·수정은 같은 대화상자.
- 시설 표: 이름, 위치, 담당(이름·번호), 좌석(빈 좌석/전체 또는 "—"), 남은 예약.

### 테스트

- `FacilityServiceTest`: 등록·수정, 담당 직원 확인, 좌석 줄이기 막힘·허용, 이용 중 좌석 수 유지, 팀룸 정원·예약 불가, 미디어 유형 변경 막힘, 새 감상 좌석으로 새 유형 예약 가능.
- `SchemaInstallerTest`: 없는 직원을 담당으로 넣으면 거부.
- `WebServerTest`: 직원이 등록·수정, 회원은 403.

### 결과: 3단계-나 (2026-12-08 완료)

- 위 설계대로 구현. 새 파일: `FacilityDao`, `FacilityService`, 모델 `Facility`·`TeamRoomInfo`·`MediaInfo`·`MediaSeat`, 직원 화면 `facility-admin.html`·`facility-admin.js`. `EmployeeDao.list()` 추가.
- 예약 쪽 보강: `ReservationDao.lockRoom`·`lockTeamRoom`·`lockMedia`가 잠근 뒤 읽은 좌석 수·정원·예약 가능 여부·유형을 돌려주고, 예약 서비스가 그 값으로 다시 검사한다. 직원이 좌석을 줄이거나 팀룸을 닫는 순간 들어온 예약도 막힌다.
- 테스트 174개 통과 (`FacilityServiceTest` 16, `SchemaInstallerTest` +1, `WebServerTest` +1).
- 화면 확인: 좌석 24 → 10은 "11번 이후 좌석에 남은 예약이 1건 있어 좌석을 줄일 수 없습니다.", 팀룸 A 정원 6 → 2는 "정원(2명)보다 인원이 많은 남은 예약이 2건 있습니다."로 막힘. 미디어 등록일은 연도까지 표시.
- 사용 중인 `library_system`에는 초기화 없이 담당 직원 외래키만 더했다(시험 예약 보존). 새로 만들 때는 `02_improvements.sql`이 넣는다.
