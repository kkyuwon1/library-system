# 새봄도서관 시스템

DB설계 팀프로젝트(도서관 DB 31개 표)를 이용자·직원 웹사이트로 확장한 프로젝트입니다.

Java(JDBC) · JDK 내장 HTTP 서버 · MySQL 8 · HTML/CSS/JS

## 구현 내용

**이용자 사이트**
- 도서 검색(제목·저자·출판사, 장르, 대출 가능 여부)
- 내 서재: 대출 현황, 연장, 대출 정지 확인, 희망 도서 신청
- 시설 예약: 열람실 좌석, 팀룸, 미디어 감상석
- 행사 신청·취소, 분실물 조회

**직원 사이트**
- 도서 등록·수정, 분실·대출 불가 처리, 기증, 추천
- 대출·반납 데스크, 회원 관리(연체자·미반납)
- 희망 도서 처리, 시설 예약 현황, 시설 관리
- 행사·분실물 관리
- 인사 관리(직원·연봉·휴가·부서, 사회복무요원·자원봉사자): 행정지원과 전용

**DB**
- 원본 스키마 보완: 기본키·외래키·검사 제약 추가, 중복 열 정리, 새 표 추가(표 33개)
- 함수·프로시저·트리거 14개 (대출 가능 확인, 연장, 연체 갱신, 행사 정원, 휴가 기간 겹침 등)
- 자동 테스트 207개 (JUnit, 테스트 전용 DB)

## 사용 방법

준비: JDK 17 이상, MySQL 8.0

1. 접속 정보: `backend/db.properties.example`을 `backend/db.properties`로 복사하고 `db.password`에 MySQL 비밀번호를 적습니다.

2. DB 생성(표 + 샘플 데이터):

   ```powershell
   cd backend; .\mvnw.cmd -q compile exec:java "-Dexec.mainClass=library.tools.SetupDb"; cd ..
   ```

3. 서버 실행 후 `http://localhost:8080/` 접속 (직원 사이트는 `/staff/`):

   ```powershell
   .\run-web.ps1
   ```

4. 로그인(ID만 입력):

   | ID | 구분 |
   |---|---|
   | `M0001` ~ `M0008` | 회원 (`M0004` 연체, `M0005` 대출 정지) |
   | `1001` ~ `1005` | 직원 (`1005`는 행정지원과, 인사 메뉴 사용) |

- 샘플 데이터로 초기화(기존 데이터는 지워짐):

  ```powershell
  cd backend; .\mvnw.cmd -q compile exec:java "-Dexec.mainClass=library.tools.SetupDb" "-Dexec.args=--reset"; cd ..
  ```
- 테스트: `cd backend; .\mvnw.cmd test` (`library_system_test` DB를 따로 만들어 씁니다).

설계·단계별 기록은 `docs/superpowers/`에 있습니다.
