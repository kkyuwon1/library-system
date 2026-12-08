# 새봄도서관 시스템

2023년 2학기 데이터베이스설계 팀프로젝트(도서관 DB 31개 표 + 자바 콘솔 프로그램 3개)를 **이용자 사이트와 직원 사이트**로 넓힌 프로젝트입니다. 화면의 모든 버튼이 MySQL에 그대로 반영됩니다.

- 자바(JDBC) + JDK 내장 HTTP 서버, 프레임워크 없음
- MySQL 8: 표 33개, 함수·프로시저·트리거 14개
- 화면은 HTML·CSS·자바스크립트(빌드 도구 없음)
- 자동 테스트 207개(JUnit, 테스트 전용 DB에서 실행)

## 할 수 있는 일

**이용자 사이트** (`http://localhost:8080/`)

| 화면 | 내용 |
|---|---|
| 홈 | 검색, 사서 추천, 인기 도서, 장르 바로가기, 다가오는 행사 |
| 자료 검색 | 제목·저자·출판사 검색, 장르, 대출 가능 여부 |
| 시설 예약 | 열람실 좌석 배치도, 팀룸 시간표, 미디어 자료와 감상 좌석 |
| 행사 | 접수 중 행사 신청·취소, 내 신청 |
| 분실물 | 보관 중인 습득물 조회 |
| 내 서재 | 대출 중·지난 대출, 연장, 대출 정지 상태, 희망 도서 신청 |

**직원 사이트** (`http://localhost:8080/staff/`, 직원 번호로 로그인)

| 메뉴 | 내용 |
|---|---|
| 자료 | 도서 관리(등록·수정·분실·대출 불가·기증·추천), 희망 도서 처리 |
| 이용자 | 대출·반납 데스크, 회원 관리(연체자·미반납) |
| 시설 | 시설 예약 현황, 시설 관리(좌석 수·팀룸·미디어) |
| 운영 | 행사 관리(신청자 보기), 분실물 관리(반환·처분) |
| 인사 | 직원 관리(연봉·휴가·부서), 요원·봉사자 — **인사 권한 부서(행정지원과)만** 보임 |

## 준비물

| 필요한 것 | 확인 |
|---|---|
| JDK 17 이상 (개발은 JDK 22) | `java -version` |
| MySQL 8.0 서버 (켜져 있어야 함) | MySQL Workbench 등으로 접속되는지 |
| 인터넷 (첫 실행 때만) | Maven Wrapper가 Maven과 라이브러리를 내려받음 |

Maven은 따로 설치하지 않아도 됩니다. `backend/mvnw.cmd`(Maven Wrapper)가 대신합니다.

## 처음 실행하기 (Windows PowerShell)

### 1. DB 접속 정보 적기

`backend/db.properties.example`을 같은 폴더에 `db.properties`로 복사하고 `db.password`에 MySQL 비밀번호를 적습니다.

```powershell
Copy-Item backend\db.properties.example backend\db.properties
```

```powershell
notepad backend\db.properties
```

- `db.properties`는 `.gitignore`에 있어 git에 올라가지 않습니다.
- `db.name`(기본 `library_system`)은 이 시스템이 새로 만드는 DB 이름입니다. 수업 때 쓴 `librarydb`는 설치 도구가 이름으로 막아 두어 건드리지 않습니다.

### 2. DB 만들기 (표 + 샘플 데이터)

```powershell
cd backend; .\mvnw.cmd -q compile exec:java "-Dexec.mainClass=library.tools.SetupDb"; cd ..
```

`library_system 준비 완료`와 함께 `표: 33개`, `도서: 24권`, `회원: 8명`, `대출 중: 5권`이 나오면 됩니다. 이미 있으면 아무것도 바꾸지 않습니다.

샘플 날짜(대출일, 예약, 행사, 휴가 등)는 설치한 날을 기준으로 잡힙니다. 며칠 지나 화면이 어색하면 아래 "샘플 데이터로 되돌리기"로 다시 만드세요.

### 3. 서버 켜기

```powershell
.\run-web.ps1
```

`도서관 시스템 서버를 시작했습니다.`가 나오면 브라우저에서 `http://localhost:8080/`을 엽니다. 끌 때는 `Ctrl+C`. 서버는 내 PC(127.0.0.1)에서만 열립니다.

PowerShell이 스크립트 실행을 막으면 이렇게 켭니다.

```powershell
powershell -ExecutionPolicy Bypass -File .\run-web.ps1
```

### 4. 로그인해 보기

비밀번호 없이 ID만 넣습니다. 숫자는 직원 번호, `M`으로 시작하면 회원입니다.

| ID | 누구 | 볼 만한 것 |
|---|---|---|
| `M0001` | 회원 김민준 | 대출 2권(1권은 연장함), 행사 신청 |
| `M0004` | 회원 최수아 | 반납 예정일이 지난 책 → 대출·연장 불가 |
| `M0005` | 회원 정도윤 | 대출 정지 중 |
| `1001` | 직원 서하늘 (열람봉사과) | 직원 사이트, 인사 메뉴 없음 |
| `1005` | 직원 문가은 (행정지원과) | 인사 메뉴(직원 관리, 요원·봉사자)까지 |

회원은 `M0001`~`M0008`, 직원은 `1001`~`1005`가 있습니다.

## 샘플 데이터로 되돌리기

화면에서 바꾼 내용을 모두 지우고 처음 상태로 다시 만듭니다. **되돌릴 수 없습니다.**

```powershell
cd backend; .\mvnw.cmd -q compile exec:java "-Dexec.mainClass=library.tools.SetupDb" "-Dexec.args=--reset"; cd ..
```

## 테스트

```powershell
cd backend; .\mvnw.cmd test; cd ..
```

- 테스트는 `db.name` 뒤에 `_test`를 붙인 DB(`library_system_test`)를 매번 지우고 새로 만들어 씁니다. 실제로 쓰는 `library_system`에는 닿지 않습니다.
- 그래서 `db.properties`의 MySQL 계정에 DB를 만들고 지울 권한이 있어야 합니다.
- 끝에 `Tests run: 207, Failures: 0`과 `BUILD SUCCESS`가 나오면 통과입니다. `db.password`가 비어 있으면 DB를 쓰는 테스트는 건너뜁니다(Skipped).

## 폴더

```
library-system/
├─ README.md
├─ run-web.ps1          서버 켜기
├─ original/            제출 당시 파일 (수정하지 않음)
├─ sql/
│  ├─ 01_schema.sql       원본 표 31개 + 대출 기록 표
│  ├─ 02_improvements.sql 원본 표의 문제 보완 (기본키·외래키·검사, 새 표)
│  ├─ 03_routines.sql     함수·프로시저·트리거
│  └─ 04_seed.sql         샘플 데이터
├─ backend/             자바 (pom.xml, mvnw.cmd, db.properties.example)
│  └─ src/main/java/library/
│     ├─ db/        접속, 설치 (librarydb 보호)
│     ├─ dao/       SQL (PreparedStatement)
│     ├─ service/   규칙 검사, 트랜잭션
│     ├─ web/       HTTP 서버, API, 세션
│     ├─ model/     데이터 모양
│     └─ tools/     SetupDb(DB 만들기), ConsoleApp(원본 콘솔 기능), LegacyDbReport
├─ web/
│  ├─ common/       API 호출 등 공통
│  ├─ user/         이용자 사이트
│  └─ staff/        직원 사이트
└─ docs/superpowers/
   ├─ specs/        전체 설계 (화면·API·스키마 보완 목록)
   └─ plans/        단계별 계획과 결과
```

## 설계에서 볼 만한 것

- **원본 스키마 보완:** 원본 표의 문제(기본키 없음, 외래키 없음, 같은 사실을 두 번 적음 등)를 `sql/02_improvements.sql`에 이유와 함께 고쳤습니다. 전체 목록은 [설계 문서](docs/superpowers/specs/2026-12-04-library-system-design.md)의 "스키마 보완 목록"에 있습니다.
- **규칙은 두 겹으로:** 서비스가 행을 잠그고(`SELECT … FOR UPDATE`) 먼저 검사해 이유를 알려 주고, DB의 검사 제약·트리거가 SQL로 직접 넣는 경우까지 막습니다(예: 행사 정원, 휴가 기간 겹침).
- **원본 콘솔 기능 이전:** 원본의 검색·신규 등록·반납 프로그램은 같은 DAO를 쓰는 `ConsoleApp`으로 옮겼습니다.

```powershell
cd backend; .\mvnw.cmd -q compile exec:java "-Dexec.mainClass=library.tools.ConsoleApp"; cd ..
```

## 하지 않은 것

- 비밀번호 로그인과 외부 공개: 원본 표에 비밀번호 열이 없어 ID만으로 로그인합니다. 그래서 내 PC 밖으로 열지 않습니다.
- 연체료 같은 금액 계산, 직원 퇴직 처리, 연차 한도(원본에 열이 없음).
- 세션은 서버 메모리에만 있어 서버를 다시 켜면 모두 로그아웃됩니다.

## 문제 해결

| 증상 | 확인할 것 |
|---|---|
| `db.properties 파일이 없습니다` | 1단계의 복사를 했는지, 파일이 `backend` 폴더에 있는지 |
| `Access denied for user` | `db.properties`의 사용자·비밀번호 (`using password: NO`면 `db.password`가 비어 있음) |
| `Communications link failure` | MySQL 서버가 켜져 있는지, `db.port`(기본 3306) |
| 화면에 "서버에 연결할 수 없습니다" | `run-web.ps1` 창이 켜져 있는지 |
| `8080번 포트를 이미 쓰고 있습니다` | 서버가 이미 켜져 있는지 (켜 둔 창을 쓰거나 끄고 다시 켜기) |
| 한글이 깨짐 | `run-web.ps1`로 켰는지 (UTF-8 출력 설정이 들어 있음) |
