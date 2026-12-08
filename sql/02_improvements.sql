-- 스키마 보완.
-- 제출 당시 스키마(01_schema.sql)는 그대로 두고, 고칠 점은 이 파일에서 고친다.

-- [0단계] ISBN: int 의 최댓값은 2,147,483,647 이라 13자리 ISBN 이 들어가지 않는다.
ALTER TABLE books MODIFY COLUMN ISBN varchar(13) DEFAULT NULL;

-- [2단계] 연장 횟수. 리포트 규칙: 한 책에 최대 2회.
ALTER TABLE borrowedbooks ADD COLUMN RenewCount int NOT NULL DEFAULT 0;

-- [2단계] 대출 이력. 반납하면 borrowedbooks 행이 지워져 기록이 남지 않던 문제를 보완한다.
-- 반납 트리거(03_routines.sql)가 한 줄씩 쌓는다.
CREATE TABLE loanhistory (
  LoanID int NOT NULL AUTO_INCREMENT,
  BookID varchar(255) NOT NULL,
  MemberID varchar(255) DEFAULT NULL,
  BorrowDate date DEFAULT NULL,
  DueDate date DEFAULT NULL,
  ReturnDate date NOT NULL,
  OverdueDays int NOT NULL DEFAULT 0,
  RenewCount int NOT NULL DEFAULT 0,
  PRIMARY KEY (LoanID),
  KEY loanhistory_member (MemberID, ReturnDate),
  KEY loanhistory_book (BookID),
  CONSTRAINT loanhistory_book_fk FOREIGN KEY (BookID) REFERENCES books (BookID),
  CONSTRAINT loanhistory_member_fk FOREIGN KEY (MemberID) REFERENCES members (MemberID)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- [2단계-나] 희망 도서. 원본은 기본키가 회원ID라 회원당 1건만 신청할 수 있었다.
-- 원본 표는 비어 있고, 기본키가 외래키 색인을 겸해 ALTER 로 바꿀 수 없어 다시 만든다.
-- 구비되면 리포트처럼 삭제하는 대신 상태를 ACQUIRED 로 바꿔 신청한 회원이 결과를 볼 수 있게 한다.
DROP TABLE desiredbooks;
CREATE TABLE desiredbooks (
  RequestID int NOT NULL AUTO_INCREMENT,
  MemberID varchar(255) NOT NULL,
  Title varchar(255) NOT NULL,
  Author varchar(255) DEFAULT NULL,
  Publisher varchar(255) DEFAULT NULL,
  RequestDate date NOT NULL,
  Status varchar(10) NOT NULL DEFAULT 'REQUESTED',
  BookID varchar(255) DEFAULT NULL,
  ProcessedDate date DEFAULT NULL,
  RejectReason varchar(255) DEFAULT NULL,
  PRIMARY KEY (RequestID),
  KEY desiredbooks_member (MemberID, Status),
  KEY desiredbooks_status (Status, RequestDate),
  CONSTRAINT desiredbooks_member_fk FOREIGN KEY (MemberID) REFERENCES members (MemberID),
  CONSTRAINT desiredbooks_book_fk FOREIGN KEY (BookID) REFERENCES books (BookID),
  CONSTRAINT desiredbooks_status_check CHECK (Status IN ('REQUESTED', 'ACQUIRED', 'REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- [2단계-나] 추천 도서: 제목·저자는 books 와 중복이라 빼고, 한 줄 평과 추천일을 둔다.
ALTER TABLE recommendedbooks
  DROP COLUMN Title,
  DROP COLUMN Author,
  ADD COLUMN Comment varchar(255) DEFAULT NULL,
  ADD COLUMN RecommendDate date DEFAULT NULL;

-- [2단계-나] 기증 도서: 기증일.
ALTER TABLE donatedbooks ADD COLUMN DonationDate date DEFAULT NULL;

-- [3단계-가] 열람실: 이름은 libraryfacilities.FacilityName 과 중복, SeatNumber 는 뜻이 없어 뺀다.
-- 좌석은 1번부터 TotalSeats 번까지. AvailableSeats 는 occupiedrooms 트리거가 맞춘다.
ALTER TABLE availablerooms
  DROP COLUMN RoomName,
  DROP COLUMN SeatNumber;

-- [3단계-나] 시설 담당 직원을 직원 표에 묶는다. 담당이 없을 수도 있어 비워 둘 수 있다.
ALTER TABLE libraryfacilities
  ADD CONSTRAINT libraryfacilities_manager_fk FOREIGN KEY (ManagerID) REFERENCES employees (EmployeeID);

-- [3단계-가] 예약 표들은 원본에 데이터가 없고 기본키가 (회원, 대상)이라 같은 대상을 다시 예약할 수 없어 다시 만든다.
DROP TABLE occupiedrooms;
DROP TABLE roomreservation;
DROP TABLE teamroomreservation;
DROP TABLE mediaseatreservation;
DROP TABLE mediareservation;

-- 열람실 좌석 예약. 열람실은 이름 글자 대신 FacilityID 로 가리킨다.
CREATE TABLE roomreservation (
  ReservationID int NOT NULL AUTO_INCREMENT,
  MemberID varchar(255) NOT NULL,
  FacilityID int NOT NULL,
  DeskNumber int NOT NULL,
  StartTime datetime NOT NULL,
  EndTime datetime NOT NULL,
  PRIMARY KEY (ReservationID),
  KEY roomreservation_seat (FacilityID, DeskNumber, StartTime),
  KEY roomreservation_member (MemberID, StartTime),
  CONSTRAINT roomreservation_member_fk FOREIGN KEY (MemberID) REFERENCES members (MemberID),
  CONSTRAINT roomreservation_room_fk FOREIGN KEY (FacilityID) REFERENCES availablerooms (FacilityID),
  CONSTRAINT roomreservation_time_check CHECK (EndTime > StartTime)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 지금 이용 중인 좌석. 한 좌석에 한 사람 (기본키). RefreshSeats 가 넣고 뺀다.
CREATE TABLE occupiedrooms (
  FacilityID int NOT NULL,
  SeatNumber int NOT NULL,
  MemberID varchar(255) NOT NULL,
  ReservationID int NOT NULL,
  StartTime datetime NOT NULL,
  EndTime datetime NOT NULL,
  PRIMARY KEY (FacilityID, SeatNumber),
  UNIQUE KEY occupiedrooms_reservation (ReservationID),
  CONSTRAINT occupiedrooms_room_fk FOREIGN KEY (FacilityID) REFERENCES availablerooms (FacilityID),
  CONSTRAINT occupiedrooms_member_fk FOREIGN KEY (MemberID) REFERENCES members (MemberID),
  CONSTRAINT occupiedrooms_reservation_fk FOREIGN KEY (ReservationID) REFERENCES roomreservation (ReservationID)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 팀룸 예약. 시작 시각과 인원을 더했고, ReservationDate 는 예약한 날.
CREATE TABLE teamroomreservation (
  ReservationID int NOT NULL AUTO_INCREMENT,
  TeamRoomID int NOT NULL,
  MemberID varchar(255) NOT NULL,
  ReservationDate date NOT NULL,
  StartTime datetime NOT NULL,
  EndTime datetime NOT NULL,
  Headcount int NOT NULL,
  PRIMARY KEY (ReservationID),
  KEY teamroomreservation_room (TeamRoomID, StartTime),
  KEY teamroomreservation_member (MemberID, StartTime),
  CONSTRAINT teamroomreservation_member_fk FOREIGN KEY (MemberID) REFERENCES members (MemberID),
  CONSTRAINT teamroomreservation_room_fk FOREIGN KEY (TeamRoomID) REFERENCES teamroom (TeamRoomID),
  CONSTRAINT teamroomreservation_time_check CHECK (EndTime > StartTime)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 미디어 자료 예약.
CREATE TABLE mediareservation (
  ReservationID int NOT NULL AUTO_INCREMENT,
  MemberID varchar(255) NOT NULL,
  MediaID int NOT NULL,
  StartTime datetime NOT NULL,
  EndTime datetime NOT NULL,
  PRIMARY KEY (ReservationID),
  KEY mediareservation_media (MediaID, StartTime),
  KEY mediareservation_member (MemberID, StartTime),
  CONSTRAINT mediareservation_member_fk FOREIGN KEY (MemberID) REFERENCES members (MemberID),
  CONSTRAINT mediareservation_media_fk FOREIGN KEY (MediaID) REFERENCES media (MediaID),
  CONSTRAINT mediareservation_time_check CHECK (EndTime > StartTime)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 미디어 감상 좌석 예약. 미디어 예약 하나에 좌석 하나. 시각은 날짜가 있는 datetime,
-- 위치는 mediauseseat 에 있으므로 MaterialRoomLocation 은 뺐다.
CREATE TABLE mediaseatreservation (
  ReservationID int NOT NULL AUTO_INCREMENT,
  MediaReservationID int NOT NULL,
  MemberID varchar(255) NOT NULL,
  MediaRoomSeatNumber int NOT NULL,
  StartTime datetime NOT NULL,
  EndTime datetime NOT NULL,
  PRIMARY KEY (ReservationID),
  UNIQUE KEY mediaseatreservation_media (MediaReservationID),
  KEY mediaseatreservation_seat (MediaRoomSeatNumber, StartTime),
  CONSTRAINT mediaseatreservation_reservation_fk FOREIGN KEY (MediaReservationID) REFERENCES mediareservation (ReservationID),
  CONSTRAINT mediaseatreservation_member_fk FOREIGN KEY (MemberID) REFERENCES members (MemberID),
  CONSTRAINT mediaseatreservation_seat_fk FOREIGN KEY (MediaRoomSeatNumber) REFERENCES mediauseseat (MediaRoomSeatNumber),
  CONSTRAINT mediaseatreservation_time_check CHECK (EndTime > StartTime)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- [4단계-가] 행사: 번호 자동, 안내에 필요한 시작 시각·장소, 접수 마감(RegistrationPeriod)은 행사 날짜(Schedule) 이전.
-- RegistrationPeriod 를 비우면 행사 날짜까지 접수한다.
ALTER TABLE events
  MODIFY EventID int NOT NULL AUTO_INCREMENT,
  ADD COLUMN StartTime time DEFAULT NULL,
  ADD COLUMN Location varchar(255) DEFAULT NULL,
  ADD CONSTRAINT events_registration_check
    CHECK (RegistrationPeriod IS NULL OR Schedule IS NULL OR RegistrationPeriod <= Schedule);

-- [4단계-가] 회원의 행사 신청. 원본에 신청 표가 없어 정원·접수 기간이 쓰이지 않았다. 한 행사에 한 번만.
-- 정원은 서비스(행사 행 잠금)와 trg_eventapplications_before_insert 가 지킨다.
CREATE TABLE eventapplications (
  ApplicationID int NOT NULL AUTO_INCREMENT,
  EventID int NOT NULL,
  MemberID varchar(255) NOT NULL,
  AppliedAt datetime NOT NULL,
  PRIMARY KEY (ApplicationID),
  UNIQUE KEY eventapplications_once (EventID, MemberID),
  KEY eventapplications_member (MemberID),
  CONSTRAINT eventapplications_event_fk FOREIGN KEY (EventID) REFERENCES events (EventID),
  CONSTRAINT eventapplications_member_fk FOREIGN KEY (MemberID) REFERENCES members (MemberID)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- [4단계-가] 분실물(습득물): 번호 자동, 처리 상태(보관 중·반환·폐기)와 처리일·메모.
ALTER TABLE lostitems
  MODIFY LostItemID int NOT NULL AUTO_INCREMENT,
  ADD COLUMN Status varchar(20) NOT NULL DEFAULT 'KEPT',
  ADD COLUMN ProcessedDate date DEFAULT NULL,
  ADD COLUMN Note varchar(255) DEFAULT NULL,
  ADD CONSTRAINT lostitems_status_check CHECK (Status IN ('KEPT', 'RETURNED', 'DISPOSED'));

-- [4단계-나] 인사 권한(인사 관리 화면·연봉)을 가진 부서. 부서 이름이 바뀌어도 권한은 이 열로 판단한다.
ALTER TABLE departments
  ADD COLUMN HRAccess tinyint(1) NOT NULL DEFAULT 0;

ALTER TABLE employees
  ADD CONSTRAINT employees_salary_check CHECK (Salary IS NULL OR Salary >= 0);

-- [4단계-나] 휴가 사용 내역: 기본키가 없어 한 건을 가리킬 수 없었다. 일수는 기간의 달력 날수와 같아야 한다.
-- 같은 직원의 기간 겹침은 서비스(직원 행 잠금)와 trg_vacation_before_insert 가 막는다.
-- 외래키가 걸린 열은 NOT NULL 로 바꿀 수 없어 외래키를 뺐다가 다시 건다.
ALTER TABLE employeevacationusage
  DROP FOREIGN KEY employeevacationusage_ibfk_1;
ALTER TABLE employeevacationusage
  ADD COLUMN VacationID int NOT NULL AUTO_INCREMENT PRIMARY KEY FIRST,
  MODIFY EmployeeID int NOT NULL,
  ADD CONSTRAINT employeevacationusage_ibfk_1 FOREIGN KEY (EmployeeID) REFERENCES employees (EmployeeID),
  MODIFY VacationStartDate date NOT NULL,
  MODIFY VacationEndDate date NOT NULL,
  MODIFY VacationDays int NOT NULL,
  ADD CONSTRAINT employeevacationusage_period_check CHECK (VacationEndDate >= VacationStartDate),
  ADD CONSTRAINT employeevacationusage_days_check
    CHECK (VacationDays = DATEDIFF(VacationEndDate, VacationStartDate) + 1);

-- [4단계-나] managers 는 publicserviceworkers.EmployeeID 와 같은 사실(담당 직원)을 두 번 적어 지운다.
DROP TABLE managers;

-- [4단계-나] 사회복무요원: 담당 직원(EmployeeID)을 직원 표에 묶고, 부서 글자는 담당 직원의 부서와 겹쳐 뺀다.
-- 복무 기간 = 소집일(ServiceStartDate) ~ 소집 해제일(ServicePeriod). WorkingHours 는 하루 근무 시간(길이).
ALTER TABLE publicserviceworkers
  MODIFY WorkerID int NOT NULL AUTO_INCREMENT,
  DROP COLUMN Department,
  MODIFY EmployeeID int NOT NULL,
  ADD COLUMN ServiceStartDate date DEFAULT NULL AFTER WorkingHours,
  ADD CONSTRAINT publicserviceworkers_manager_fk FOREIGN KEY (EmployeeID) REFERENCES employees (EmployeeID),
  ADD CONSTRAINT publicserviceworkers_period_check
    CHECK (ServiceStartDate IS NULL OR ServicePeriod IS NULL OR ServiceStartDate <= ServicePeriod);

-- [4단계-나] 자원봉사자: 한 사람에 봉사일·인정 시간이 하나뿐이라 활동 기록을 새 표로 나눈다.
-- 부서 글자는 담당 직원(Manager)의 부서와 겹쳐 뺀다.
ALTER TABLE volunteer
  DROP FOREIGN KEY volunteer_ibfk_1;
ALTER TABLE volunteer
  MODIFY WorkerID int NOT NULL AUTO_INCREMENT,
  DROP COLUMN Department,
  DROP COLUMN VolunteerDate,
  DROP COLUMN RecognizedHours,
  MODIFY Manager int NOT NULL,
  ADD CONSTRAINT volunteer_ibfk_1 FOREIGN KEY (Manager) REFERENCES employees (EmployeeID);

-- [4단계-나] 자원봉사 활동 기록. 한 사람 하루 한 건. RecognizedHours 는 그날 인정 시간(길이).
CREATE TABLE volunteeractivities (
  ActivityID int NOT NULL AUTO_INCREMENT,
  WorkerID int NOT NULL,
  ActivityDate date NOT NULL,
  RecognizedHours time NOT NULL,
  Description varchar(255) DEFAULT NULL,
  PRIMARY KEY (ActivityID),
  UNIQUE KEY volunteeractivities_day (WorkerID, ActivityDate),
  CONSTRAINT volunteeractivities_volunteer_fk FOREIGN KEY (WorkerID) REFERENCES volunteer (WorkerID),
  CONSTRAINT volunteeractivities_hours_check CHECK (RecognizedHours > '00:00:00')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
