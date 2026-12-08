-- 자동 테스트용 고정 데이터. 테스트가 이 값들을 그대로 기대하므로 바꿀 때는 테스트도 함께 본다.

INSERT INTO bookgenres (GenreID, GenreName) VALUES
  (1, '소설'), (2, '과학'), (3, '역사');

INSERT INTO books (BookID, ISBN, Title, Author, Publisher, StorageRoom, GenreID) VALUES
  ('T001', '9790000000011', '데이터베이스 개론', '김데이터', '한빛', '제1자료실', 2),
  ('T002', '9790000000028', '데이터 과학 입문', '이분석', '길벗', '제1자료실', 2),
  ('T003', '9790000000035', '조선의 역사', '박역사', '창비', '제2자료실', 3),
  ('T004', '9790000000042', '바다의 소설', '최바다', '문학동네', '제2자료실', 1),
  ('T005', '9790000000059', '100% 활용법', '정활용', '한빛', '제1자료실', NULL),
  ('T006', '9790000000066', 'It''s SQL', 'O''Neil', 'Pearson', '제3자료실', 2);

INSERT INTO members (MemberID, MemberName, PhoneNumber) VALUES
  ('M001', '홍길동', '010-0000-0001'),
  ('M002', '김영희', '010-0000-0002');

-- T002 는 대출 중(반납 예정 7일 뒤), T003 은 대출 불가, T004 는 분실. 나머지는 대출 가능.
-- 날짜는 CURDATE() 기준이라 테스트를 언제 돌려도 같은 상황이 된다.
INSERT INTO borrowedbooks (BookID, BorrowDate, DueDate, MemberID) VALUES
  ('T002', CURDATE() - INTERVAL 7 DAY, CURDATE() + INTERVAL 7 DAY, 'M001');

INSERT INTO unborrowablebooks (BookID, Reason) VALUES ('T003', '훼손');

INSERT INTO lostbooks (BookID, LostDate) VALUES ('T004', '2026-10-01');

-- 4단계-나: 2번 부서만 인사 권한
INSERT INTO departments (DepartmentID, DepartmentName, DepartmentLocation, HRAccess) VALUES
  (1, '열람봉사과', '1층', 0),
  (2, '행정지원과', '3층', 1);

-- 9002 는 부서가 없는 직원, 9003 은 인사 담당
INSERT INTO employees (EmployeeID, EmployeeName, DepartmentID, Salary) VALUES
  (9001, '직원일', 1, 36000000.00),
  (9002, '직원이', NULL, 36000000.00),
  (9003, '직원삼', 2, 36000000.00);

-- 3단계: 열람실 2곳(10석, 4석), 팀룸 3곳(3번은 예약 불가), 미디어 자료 3개, 감상 좌석 2석(DVD 1, 블루레이 1)
INSERT INTO libraryfacilities (FacilityID, FacilityName, ManagerID, Location) VALUES
  (1, '시험열람실1', 9001, '2층'),
  (2, '시험열람실2', 9001, '3층');
INSERT INTO availablerooms (FacilityID, TotalSeats, AvailableSeats) VALUES
  (1, 10, 10),
  (2, 4, 4);
INSERT INTO teamroom (TeamRoomID, TeamRoomName, AvailableSeats, ReservationAvailable) VALUES
  (1, '시험팀룸A', 6, 1),
  (2, '시험팀룸B', 4, 1),
  (3, '시험팀룸C', 8, 0);
INSERT INTO media (MediaID, MediaType, MediaTitle, MediaAuthor, StorageLocation, RegistrationDate) VALUES
  (1, 'DVD', '시험영화1', '감독1', 'A-1', '2025-01-01'),
  (2, 'DVD', '시험영화2', '감독2', 'A-2', '2025-01-01'),
  (3, '블루레이', '시험영화3', '감독3', 'B-1', '2025-01-01');
INSERT INTO mediauseseat (MediaRoomSeatNumber, MaterialRoomLocation, MediaType) VALUES
  (1, '창가', 'DVD'),
  (2, '중앙', '블루레이');

-- 4단계: 행사 유형 2개(2번은 2030-01-31까지 운영). 행사·신청·습득물은 테스트가 만든다.
INSERT INTO eventtypes (EventTypeID, EventTypeName, ParticipationCondition, HoldingPeriod) VALUES
  (1, '시험강연', '누구나', NULL),
  (2, '시험교실', '초등학생', '2030-01-31');
