-- 샘플 데이터. 화면을 확인하기 위한 것으로, ISBN 과 전화번호는 실제 값이 아니다.
-- 단계가 진행되면서 다른 테이블의 데이터를 이 파일에 추가한다.

INSERT INTO bookgenres (GenreID, GenreName) VALUES
  (1, '소설'), (2, '과학'), (3, '역사'), (4, '인문'), (5, '컴퓨터'), (6, '에세이'), (7, '아동');

INSERT INTO books (BookID, ISBN, Title, Author, Publisher, StorageRoom, GenreID) VALUES
  ('B0001', '9790000001001', '데미안', '헤르만 헤세', '민음사', '제1자료실', 1),
  ('B0002', '9790000001001', '데미안', '헤르만 헤세', '민음사', '제1자료실', 1),
  ('B0003', '9790000001018', '1984', '조지 오웰', '민음사', '제1자료실', 1),
  ('B0004', '9790000001025', '채식주의자', '한강', '창비', '제1자료실', 1),
  ('B0005', '9790000001032', '소년이 온다', '한강', '창비', '제1자료실', 1),
  ('B0006', '9790000001049', '아몬드', '손원평', '창비', '제1자료실', 1),
  ('B0007', '9790000001056', '나미야 잡화점의 기적', '히가시노 게이고', '현대문학', '제1자료실', 1),
  ('B0008', '9790000002008', '코스모스', '칼 세이건', '사이언스북스', '제2자료실', 2),
  ('B0009', '9790000002015', '이기적 유전자', '리처드 도킨스', '을유문화사', '제2자료실', 2),
  ('B0010', '9790000002022', '거의 모든 것의 역사', '빌 브라이슨', '까치', '제2자료실', 2),
  ('B0011', '9790000003005', '사피엔스', '유발 하라리', '김영사', '제2자료실', 3),
  ('B0012', '9790000003012', '총, 균, 쇠', '재레드 다이아몬드', '김영사', '제2자료실', 3),
  ('B0013', '9790000003029', '역사의 쓸모', '최태성', '다산초당', '제2자료실', 3),
  ('B0014', '9790000004002', '정의란 무엇인가', '마이클 샌델', '와이즈베리', '제2자료실', 4),
  ('B0015', '9790000004019', '미움받을 용기', '기시미 이치로', '인플루엔셜', '제2자료실', 4),
  ('B0016', '9790000005009', 'Clean Code', 'Robert C. Martin', 'Prentice Hall', '제3자료실', 5),
  ('B0017', '9790000005016', 'Database System Concepts', 'Abraham Silberschatz', 'McGraw-Hill', '제3자료실', 5),
  ('B0018', '9790000005023', '이것이 MySQL이다', '우재남', '한빛미디어', '제3자료실', 5),
  ('B0019', '9790000005030', '혼자 공부하는 SQL', '우재남', '한빛미디어', '제3자료실', 5),
  ('B0020', '9790000005047', 'Java의 정석', '남궁성', '도우출판', '제3자료실', 5),
  ('B0021', '9790000006006', '여행의 이유', '김영하', '문학동네', '제1자료실', 6),
  ('B0022', '9790000007003', '어린 왕자', '생텍쥐페리', '열린책들', '어린이자료실', 7),
  ('B0023', '9790000007010', '해리 포터와 마법사의 돌', 'J.K. 롤링', '문학수첩', '어린이자료실', 7),
  ('B0024', '9790000007027', '마당을 나온 암탉', '황선미', '사계절', '어린이자료실', 7);

INSERT INTO members (MemberID, MemberName, PhoneNumber) VALUES
  ('M0001', '김민준', '010-0000-1001'),
  ('M0002', '이서연', '010-0000-1002'),
  ('M0003', '박지호', '010-0000-1003'),
  ('M0004', '최수아', '010-0000-1004'),
  ('M0005', '정도윤', '010-0000-1005'),
  ('M0006', '강하은', '010-0000-1006'),
  ('M0007', '조예준', '010-0000-1007'),
  ('M0008', '윤지우', '010-0000-1008');

-- 대출 중인 책 5권. B0012 는 반납 예정일이 지난 상태, B0008 은 한 번 연장한 상태.
INSERT INTO borrowedbooks (BookID, BorrowDate, DueDate, MemberID, RenewCount) VALUES
  ('B0001', CURDATE() - INTERVAL 3 DAY,  CURDATE() + INTERVAL 11 DAY, 'M0001', 0),
  ('B0008', CURDATE() - INTERVAL 17 DAY, CURDATE() + INTERVAL 4 DAY,  'M0001', 1),
  ('B0016', CURDATE() - INTERVAL 6 DAY,  CURDATE() + INTERVAL 8 DAY,  'M0002', 0),
  ('B0018', CURDATE() - INTERVAL 13 DAY, CURDATE() + INTERVAL 1 DAY,  'M0003', 0),
  ('B0012', CURDATE() - INTERVAL 20 DAY, CURDATE() - INTERVAL 6 DAY,  'M0004', 0);

-- 지난 대출. M0005 는 어제 3일 늦게 반납해 이틀 뒤까지 대출 정지.
INSERT INTO loanhistory (BookID, MemberID, BorrowDate, DueDate, ReturnDate, OverdueDays, RenewCount) VALUES
  ('B0003', 'M0001', CURDATE() - INTERVAL 60 DAY, CURDATE() - INTERVAL 46 DAY, CURDATE() - INTERVAL 48 DAY, 0, 0),
  ('B0014', 'M0001', CURDATE() - INTERVAL 40 DAY, CURDATE() - INTERVAL 19 DAY, CURDATE() - INTERVAL 20 DAY, 0, 1),
  ('B0005', 'M0005', CURDATE() - INTERVAL 18 DAY, CURDATE() - INTERVAL 4 DAY,  CURDATE() - INTERVAL 1 DAY,  3, 0),
  ('B0020', 'M0002', CURDATE() - INTERVAL 30 DAY, CURDATE() - INTERVAL 16 DAY, CURDATE() - INTERVAL 16 DAY, 0, 0);

INSERT INTO latemembers (MemberID, PenaltyDueDate) VALUES
  ('M0005', CURDATE() + INTERVAL 2 DAY);

INSERT INTO unborrowablebooks (BookID, Reason) VALUES
  ('B0017', '참고도서 (관내 열람만 가능)'),
  ('B0010', '훼손으로 수선 중');

INSERT INTO lostbooks (BookID, LostDate) VALUES
  ('B0023', CURDATE() - INTERVAL 40 DAY);

-- 직원. 직원 번호(숫자)로 로그인하면 직원 사이트를 쓸 수 있다.
-- [4단계-나] 행정지원과(HRAccess = 1)만 인사 관리를 쓴다. Salary 는 연봉(원).
INSERT INTO departments (DepartmentID, DepartmentName, DepartmentLocation, HRAccess) VALUES
  (1, '열람봉사과', '1층', 0),
  (2, '자료관리과', '2층', 0),
  (3, '시설운영과', '지하 1층', 0),
  (4, '행정지원과', '3층', 1);

INSERT INTO employees (EmployeeID, EmployeeName, DepartmentID, Salary) VALUES
  (1001, '서하늘', 1, 38400000.00),
  (1002, '임도현', 2, 40800000.00),
  (1003, '배수진', 2, 37200000.00),
  (1004, '노태윤', 3, 36000000.00),
  (1005, '문가은', 4, 39600000.00);

-- 반납 예정일이 지난 B0012 를 미반납 목록(unreturnedbooks)에 넣는다.
CALL RefreshOverdue();

-- [2단계-나] 최근 3개월 인기 도서를 보이기 위한 지난 대출. B0015 의 M0001 대출은 3개월보다 오래돼 집계에서 빠진다.
INSERT INTO loanhistory (BookID, MemberID, BorrowDate, DueDate, ReturnDate, OverdueDays, RenewCount) VALUES
  ('B0011', 'M0002', CURDATE() - INTERVAL 80 DAY,  CURDATE() - INTERVAL 66 DAY, CURDATE() - INTERVAL 70 DAY, 0, 0),
  ('B0011', 'M0003', CURDATE() - INTERVAL 50 DAY,  CURDATE() - INTERVAL 36 DAY, CURDATE() - INTERVAL 40 DAY, 0, 0),
  ('B0011', 'M0006', CURDATE() - INTERVAL 25 DAY,  CURDATE() - INTERVAL 11 DAY, CURDATE() - INTERVAL 12 DAY, 0, 0),
  ('B0006', 'M0007', CURDATE() - INTERVAL 45 DAY,  CURDATE() - INTERVAL 31 DAY, CURDATE() - INTERVAL 33 DAY, 0, 0),
  ('B0006', 'M0008', CURDATE() - INTERVAL 20 DAY,  CURDATE() - INTERVAL 6 DAY,  CURDATE() - INTERVAL 8 DAY,  0, 0),
  ('B0015', 'M0003', CURDATE() - INTERVAL 70 DAY,  CURDATE() - INTERVAL 56 DAY, CURDATE() - INTERVAL 58 DAY, 0, 0),
  ('B0015', 'M0001', CURDATE() - INTERVAL 120 DAY, CURDATE() - INTERVAL 106 DAY, CURDATE() - INTERVAL 110 DAY, 0, 0),
  ('B0002', 'M0006', CURDATE() - INTERVAL 35 DAY,  CURDATE() - INTERVAL 21 DAY, CURDATE() - INTERVAL 22 DAY, 0, 0);

-- [2단계-나] 분류 (한국십진분류 예시)
INSERT INTO bookclassification (BookID, ClassificationName) VALUES
  ('B0001', '853 독일소설'), ('B0002', '853 독일소설'), ('B0003', '843 영미소설'),
  ('B0008', '440 천문학'), ('B0011', '909 세계사'), ('B0016', '005 프로그래밍');

-- [2단계-나] 기증 도서
INSERT INTO donatedbooks (BookID, DonorID, DonationDate) VALUES
  ('B0021', 'M0002', CURDATE() - INTERVAL 30 DAY),
  ('B0024', 'M0007', CURDATE() - INTERVAL 12 DAY);

-- [2단계-나] 사서 추천
INSERT INTO recommendedbooks (BookID, EmployeeID, Comment, RecommendDate) VALUES
  ('B0011', 1001, '인류사를 한 권으로 훑는 입문서', CURDATE() - INTERVAL 10 DAY),
  ('B0004', 1002, '2024 노벨문학상 작가의 대표작', CURDATE() - INTERVAL 7 DAY),
  ('B0022', 1001, '어른이 되어 다시 읽는 동화', CURDATE() - INTERVAL 3 DAY);

-- [2단계-나] 희망 도서 신청: 대기 2건, 구비 1건, 반려 1건
INSERT INTO desiredbooks (MemberID, Title, Author, Publisher, RequestDate, Status, BookID, ProcessedDate, RejectReason) VALUES
  ('M0001', '불편한 편의점', '김호연', '나무옆의자', CURDATE() - INTERVAL 5 DAY, 'REQUESTED', NULL, NULL, NULL),
  ('M0003', '프로젝트 헤일메리', '앤디 위어', '알에이치코리아', CURDATE() - INTERVAL 10 DAY, 'REQUESTED', NULL, NULL, NULL),
  ('M0005', '역사의 쓸모', '최태성', '다산초당', CURDATE() - INTERVAL 50 DAY, 'ACQUIRED', 'B0013', CURDATE() - INTERVAL 45 DAY, NULL),
  ('M0004', '해리 포터와 비밀의 방', 'J.K. 롤링', '문학수첩', CURDATE() - INTERVAL 20 DAY, 'REJECTED', NULL, CURDATE() - INTERVAL 18 DAY, '시리즈 전권 일괄 구입 예정');

-- [3단계-가] 시설. 열람실 2곳, 팀룸 3곳(C 는 보수 중이라 예약 불가), 미디어 자료 8개와 감상 좌석 6석.
INSERT INTO libraryfacilities (FacilityID, FacilityName, ManagerID, Location) VALUES
  (1, '제1열람실', 1003, '본관 2층'),
  (2, '제2열람실', 1003, '본관 3층'),
  (3, '팀룸', 1004, '본관 4층'),
  (4, '미디어실', 1005, '본관 1층');

INSERT INTO availablerooms (FacilityID, TotalSeats, AvailableSeats) VALUES
  (1, 24, 24),
  (2, 16, 16);

INSERT INTO teamroom (TeamRoomID, TeamRoomName, AvailableSeats, ReservationAvailable) VALUES
  (1, '팀룸 A', 6, 1),
  (2, '팀룸 B', 4, 1),
  (3, '팀룸 C', 8, 0);

INSERT INTO media (MediaID, MediaType, MediaTitle, MediaAuthor, StorageLocation, RegistrationDate) VALUES
  (1, 'DVD', '인터스텔라', '크리스토퍼 놀란', '미디어실 A-1', CURDATE() - INTERVAL 400 DAY),
  (2, 'DVD', '기생충', '봉준호', '미디어실 A-2', CURDATE() - INTERVAL 380 DAY),
  (3, 'DVD', '코코', '리 언크리치', '미디어실 A-3', CURDATE() - INTERVAL 300 DAY),
  (4, '블루레이', '듄', '드니 빌뇌브', '미디어실 B-1', CURDATE() - INTERVAL 200 DAY),
  (5, '블루레이', '라라랜드', '데이미언 셔젤', '미디어실 B-2', CURDATE() - INTERVAL 150 DAY),
  (6, '블루레이', '나의 문어 선생님', '피파 에를리히', '미디어실 B-3', CURDATE() - INTERVAL 90 DAY),
  (7, '오디오북', '어린 왕자', '생텍쥐페리', '미디어실 C-1', CURDATE() - INTERVAL 60 DAY),
  (8, '오디오북', '데미안', '헤르만 헤세', '미디어실 C-2', CURDATE() - INTERVAL 30 DAY);

INSERT INTO mediauseseat (MediaRoomSeatNumber, MaterialRoomLocation, MediaType) VALUES
  (1, '미디어실 창가', 'DVD'),
  (2, '미디어실 창가', 'DVD'),
  (3, '미디어실 중앙', '블루레이'),
  (4, '미디어실 중앙', '블루레이'),
  (5, '미디어실 안쪽', '오디오북'),
  (6, '미디어실 안쪽', '오디오북');

-- [3단계-가] 예약. 열람실 4석은 지금 이용 중(한 시간 전부터 두 시간 뒤까지), 나머지는 내일 이후.
SET @this_hour = TIMESTAMP(DATE_FORMAT(NOW(), '%Y-%m-%d %H:00:00'));
INSERT INTO roomreservation (MemberID, FacilityID, DeskNumber, StartTime, EndTime) VALUES
  ('M0002', 1, 3,  @this_hour - INTERVAL 1 HOUR, @this_hour + INTERVAL 2 HOUR),
  ('M0003', 1, 4,  @this_hour - INTERVAL 1 HOUR, @this_hour + INTERVAL 2 HOUR),
  ('M0006', 1, 12, @this_hour - INTERVAL 1 HOUR, @this_hour + INTERVAL 2 HOUR),
  ('M0007', 2, 1,  @this_hour - INTERVAL 1 HOUR, @this_hour + INTERVAL 2 HOUR),
  ('M0001', 1, 7,  TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '10:00:00'), TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '13:00:00')),
  ('M0004', 2, 5,  TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '09:00:00'), TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '12:00:00'));
CALL RefreshSeats(NOW());

INSERT INTO teamroomreservation (TeamRoomID, MemberID, ReservationDate, StartTime, EndTime, Headcount) VALUES
  (1, 'M0002', CURDATE(), TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '14:00:00'), TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '16:00:00'), 4),
  (2, 'M0005', CURDATE() - INTERVAL 1 DAY, TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '10:00:00'), TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '12:00:00'), 3),
  (1, 'M0001', CURDATE(), TIMESTAMP(CURDATE() + INTERVAL 2 DAY, '15:00:00'), TIMESTAMP(CURDATE() + INTERVAL 2 DAY, '17:00:00'), 5);

INSERT INTO mediareservation (ReservationID, MemberID, MediaID, StartTime, EndTime) VALUES
  (1, 'M0003', 1, TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '15:00:00'), TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '17:00:00')),
  (2, 'M0008', 4, TIMESTAMP(CURDATE() + INTERVAL 2 DAY, '11:00:00'), TIMESTAMP(CURDATE() + INTERVAL 2 DAY, '13:00:00'));
INSERT INTO mediaseatreservation (MediaReservationID, MemberID, MediaRoomSeatNumber, StartTime, EndTime) VALUES
  (1, 'M0003', 1, TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '15:00:00'), TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '17:00:00')),
  (2, 'M0008', 3, TIMESTAMP(CURDATE() + INTERVAL 2 DAY, '11:00:00'), TIMESTAMP(CURDATE() + INTERVAL 2 DAY, '13:00:00'));

-- [4단계-가] 행사. 1·3·6 접수 중(6은 정원 없음), 2 정원 마감, 4 접수 마감, 5 종료.
INSERT INTO eventtypes (EventTypeID, EventTypeName, ParticipationCondition, HoldingPeriod) VALUES
  (1, '저자 강연', '누구나', NULL),
  (2, '어린이 독서교실', '초등학생과 보호자', CURDATE() + INTERVAL 90 DAY),
  (3, '북클럽', '도서관 회원', NULL),
  (4, '영화 상영회', '누구나', NULL);

INSERT INTO events (EventID, EventName, EventTypeID, Schedule, RegistrationPeriod, NumberOfPeople, StartTime, Location) VALUES
  (1, '과학책 함께 읽기 강연', 1, CURDATE() + INTERVAL 12 DAY, CURDATE() + INTERVAL 10 DAY, 40, '19:00', '본관 지하 1층 강당'),
  (2, '겨울방학 어린이 독서교실', 2, CURDATE() + INTERVAL 20 DAY, CURDATE() + INTERVAL 15 DAY, 3, '10:00', '어린이 자료실'),
  (3, '북클럽: 고전 다시 읽기', 3, CURDATE() + INTERVAL 5 DAY, CURDATE() + INTERVAL 3 DAY, 12, '15:00', '본관 4층 세미나실'),
  (4, '주말 가족 영화 상영회', 4, CURDATE() + INTERVAL 2 DAY, CURDATE() - INTERVAL 1 DAY, 60, '14:00', '미디어실'),
  (5, '가을 시 낭독회', 1, CURDATE() - INTERVAL 20 DAY, CURDATE() - INTERVAL 25 DAY, 30, '18:00', '본관 지하 1층 강당'),
  (6, '신간 소개의 밤', 3, CURDATE() + INTERVAL 30 DAY, NULL, NULL, '19:30', '본관 1층 로비');

INSERT INTO eventapplications (EventID, MemberID, AppliedAt) VALUES
  (1, 'M0001', NOW() - INTERVAL 3 DAY),
  (1, 'M0003', NOW() - INTERVAL 2 DAY),
  (2, 'M0002', NOW() - INTERVAL 6 DAY),
  (2, 'M0004', NOW() - INTERVAL 5 DAY),
  (2, 'M0005', NOW() - INTERVAL 4 DAY),
  (3, 'M0001', NOW() - INTERVAL 1 DAY),
  (4, 'M0006', NOW() - INTERVAL 7 DAY),
  (5, 'M0007', NOW() - INTERVAL 30 DAY),
  (5, 'M0008', NOW() - INTERVAL 29 DAY);

-- [4단계-가] 습득물. 6번은 보관 30일이 지난 것, 3번은 반환, 7·8번은 처분.
INSERT INTO lostitems (LostItemID, Type, FoundLocation, FoundDate, Status, ProcessedDate, Note) VALUES
  (1, '우산', '본관 1층 로비', CURDATE() - INTERVAL 2 DAY, 'KEPT', NULL, NULL),
  (2, '무선 이어폰', '제1열람실', CURDATE() - INTERVAL 5 DAY, 'KEPT', NULL, NULL),
  (3, '지갑', '제2열람실', CURDATE() - INTERVAL 10 DAY, 'RETURNED', CURDATE() - INTERVAL 8 DAY, '본인 확인 후 반환'),
  (4, '텀블러', '팀룸 A', CURDATE() - INTERVAL 12 DAY, 'KEPT', NULL, NULL),
  (5, 'USB 메모리', '미디어실', CURDATE() - INTERVAL 20 DAY, 'KEPT', NULL, NULL),
  (6, '목도리', '어린이 자료실', CURDATE() - INTERVAL 40 DAY, 'KEPT', NULL, NULL),
  (7, '교통카드', '본관 2층 복도', CURDATE() - INTERVAL 45 DAY, 'DISPOSED', CURDATE() - INTERVAL 15 DAY, '경찰서 이관'),
  (8, '안경', '제1열람실', CURDATE() - INTERVAL 60 DAY, 'DISPOSED', CURDATE() - INTERVAL 30 DAY, '보관 기간 경과 폐기');

-- [4단계-나] 휴가 사용 내역: 지난 휴가, 지금 휴가 중(1003), 예정된 휴가.
INSERT INTO employeevacationusage (EmployeeID, VacationStartDate, VacationEndDate, VacationReason, VacationDays) VALUES
  (1001, CURDATE() - INTERVAL 60 DAY, CURDATE() - INTERVAL 58 DAY, '연차', 3),
  (1002, CURDATE() - INTERVAL 20 DAY, CURDATE() - INTERVAL 20 DAY, '병가', 1),
  (1003, CURDATE() - INTERVAL 1 DAY,  CURDATE() + INTERVAL 1 DAY,  '연차', 3),
  (1004, CURDATE() + INTERVAL 10 DAY, CURDATE() + INTERVAL 14 DAY, '하계 휴가', 5),
  (1001, CURDATE() + INTERVAL 25 DAY, CURDATE() + INTERVAL 25 DAY, '경조사', 1);

-- [4단계-나] 사회복무요원: 복무 중 2명, 소집 해제 1명. WorkingHours 는 하루 근무 시간.
INSERT INTO publicserviceworkers (PublicServiceWorkerName, PhoneNumber, WorkingHours, ServiceStartDate, ServicePeriod, EmployeeID) VALUES
  ('강민준', '010-3100-2201', '08:00:00', CURDATE() - INTERVAL 300 DAY, CURDATE() + INTERVAL 430 DAY, 1004),
  ('오세훈', '010-3100-2202', '08:00:00', CURDATE() - INTERVAL 120 DAY, CURDATE() + INTERVAL 610 DAY, 1001),
  ('윤재석', '010-3100-2203', '08:00:00', CURDATE() - INTERVAL 760 DAY, CURDATE() - INTERVAL 30 DAY,  1004);

-- [4단계-나] 자원봉사자와 활동 기록.
INSERT INTO volunteer (VolunteerName, PhoneNumber, Manager) VALUES
  ('한지우', '010-4200-3301', 1001),
  ('정예린', '010-4200-3302', 1002),
  ('송유나', '010-4200-3303', 1001);

INSERT INTO volunteeractivities (WorkerID, ActivityDate, RecognizedHours, Description) VALUES
  (1, CURDATE() - INTERVAL 21 DAY, '03:00:00', '서가 정리'),
  (1, CURDATE() - INTERVAL 14 DAY, '03:00:00', '서가 정리'),
  (1, CURDATE() - INTERVAL 7 DAY,  '04:00:00', '어린이 독서교실 보조'),
  (2, CURDATE() - INTERVAL 10 DAY, '02:30:00', '도서 라벨 작업'),
  (2, CURDATE() - INTERVAL 3 DAY,  '02:00:00', '도서 라벨 작업');
