-- 함수·프로시저·트리거. 리포트 2.3절의 설계를 실제로 돌아가게 옮겼다.
-- 규칙 숫자(대출 권수, 연장 일수, 연장 횟수)는 자바의 LoanPolicy 가 인자로 넘긴다.
-- 날짜는 모두 CURDATE() 기준이다.
--
-- 대출 정지(latemembers.PenaltyDueDate): 이 날짜부터 다시 빌릴 수 있다.
-- 예) 3일 늦게 반납 → 반납일 + 3일. 그 전날까지 정지.

DROP FUNCTION IF EXISTS CheckCanBorrow;
DROP PROCEDURE IF EXISTS ExtendLoan;
DROP PROCEDURE IF EXISTS RefreshOverdue;
DROP PROCEDURE IF EXISTS UpdateMemberInfo;
DROP TRIGGER IF EXISTS trg_borrowedbooks_after_delete;
DROP TRIGGER IF EXISTS trg_books_after_insert;
DROP FUNCTION IF EXISTS CheckBookStock;
DROP FUNCTION IF EXISTS SameBook;
DROP PROCEDURE IF EXISTS TopBorrowedBooks;
DROP PROCEDURE IF EXISTS RefreshSeats;
DROP TRIGGER IF EXISTS trg_occupiedrooms_after_insert;
DROP TRIGGER IF EXISTS trg_occupiedrooms_after_delete;
DROP TRIGGER IF EXISTS trg_eventapplications_before_insert;
DROP TRIGGER IF EXISTS trg_vacation_before_insert;

DELIMITER //

-- 추가 대출 여부 확인.
-- OK, PENALTY(대출 정지 중), OVERDUE(반납 예정일이 지난 책을 갖고 있음), LIMIT(이미 maxBooks 권) 중 하나.
CREATE FUNCTION CheckCanBorrow(p_member varchar(255), p_max_books int)
RETURNS varchar(10)
READS SQL DATA
BEGIN
  IF EXISTS (SELECT 1 FROM latemembers
             WHERE MemberID = p_member AND PenaltyDueDate > CURDATE()) THEN
    RETURN 'PENALTY';
  END IF;
  IF EXISTS (SELECT 1 FROM borrowedbooks
             WHERE MemberID = p_member AND DueDate < CURDATE()) THEN
    RETURN 'OVERDUE';
  END IF;
  IF (SELECT COUNT(*) FROM borrowedbooks WHERE MemberID = p_member) >= p_max_books THEN
    RETURN 'LIMIT';
  END IF;
  RETURN 'OK';
END //

-- 대출 연장. 리포트의 ExtendDueDate 함수는 데이터를 바꾸므로 프로시저로 옮겼다.
-- p_result: OK, NOT_BORROWED, OVERDUE(이 책이 이미 연체), PENALTY(대출 정지 중), LIMIT(연장 횟수 다 씀)
CREATE PROCEDURE ExtendLoan(IN p_book varchar(255), IN p_days int, IN p_max_renewals int,
                            OUT p_result varchar(12))
BEGIN
  DECLARE v_member varchar(255);
  DECLARE v_due date;
  DECLARE v_count int;

  SELECT MemberID, DueDate, RenewCount INTO v_member, v_due, v_count
    FROM borrowedbooks WHERE BookID = p_book FOR UPDATE;

  IF v_due IS NULL THEN
    SET p_result = 'NOT_BORROWED';
  ELSEIF v_due < CURDATE() THEN
    SET p_result = 'OVERDUE';
  ELSEIF EXISTS (SELECT 1 FROM latemembers
                 WHERE MemberID = v_member AND PenaltyDueDate > CURDATE()) THEN
    SET p_result = 'PENALTY';
  ELSEIF v_count >= p_max_renewals THEN
    SET p_result = 'LIMIT';
  ELSE
    UPDATE borrowedbooks
       SET DueDate = DueDate + INTERVAL p_days DAY, RenewCount = RenewCount + 1
     WHERE BookID = p_book;
    SET p_result = 'OK';
  END IF;
END //

-- 미반납(연체) 목록과 대출 정지 목록을 오늘 날짜에 맞춘다.
-- 반납 예정일이 지난 대출은 unreturnedbooks 에 넣고, 정지가 끝난 회원은 latemembers 에서 뺀다.
CREATE PROCEDURE RefreshOverdue()
BEGIN
  INSERT INTO unreturnedbooks (MemberID, BookID, DueDate)
  SELECT b.MemberID, b.BookID, b.DueDate FROM borrowedbooks b WHERE b.DueDate < CURDATE()
  ON DUPLICATE KEY UPDATE MemberID = b.MemberID, DueDate = b.DueDate;

  DELETE u FROM unreturnedbooks u
    LEFT JOIN borrowedbooks b ON b.BookID = u.BookID
   WHERE b.BookID IS NULL OR b.DueDate >= CURDATE();

  DELETE FROM latemembers WHERE PenaltyDueDate <= CURDATE();
END //

-- 회원 정보 업데이트 (리포트의 UpdateMemberInfo 와 같다).
CREATE PROCEDURE UpdateMemberInfo(IN p_id varchar(255), IN p_name varchar(255), IN p_phone varchar(255))
BEGIN
  UPDATE members SET MemberName = p_name, PhoneNumber = p_phone WHERE MemberID = p_id;
END //

-- 반납(borrowedbooks 에서 삭제) 뒤처리: 이력 기록, 미반납 목록에서 삭제, 늦었으면 늦은 날수만큼 대출 정지.
CREATE TRIGGER trg_borrowedbooks_after_delete
AFTER DELETE ON borrowedbooks
FOR EACH ROW
BEGIN
  DECLARE v_late int DEFAULT GREATEST(DATEDIFF(CURDATE(), OLD.DueDate), 0);
  DECLARE v_until date DEFAULT CURDATE() + INTERVAL GREATEST(DATEDIFF(CURDATE(), OLD.DueDate), 0) DAY;

  INSERT INTO loanhistory (BookID, MemberID, BorrowDate, DueDate, ReturnDate, OverdueDays, RenewCount)
  VALUES (OLD.BookID, OLD.MemberID, OLD.BorrowDate, OLD.DueDate, CURDATE(), v_late, OLD.RenewCount);

  DELETE FROM unreturnedbooks WHERE BookID = OLD.BookID;

  IF v_late > 0 AND OLD.MemberID IS NOT NULL THEN
    INSERT INTO latemembers (MemberID, PenaltyDueDate) VALUES (OLD.MemberID, v_until)
    ON DUPLICATE KEY UPDATE PenaltyDueDate = GREATEST(COALESCE(PenaltyDueDate, v_until), v_until);
  END IF;
END //

-- 같은 도서인지: 도서명이 같고(띄어쓰기 무시), 저자가 양쪽 다 있으면 저자도 같아야 한다(띄어쓰기 무시).
-- 한쪽에 저자가 없으면 도서명만 본다. 대소문자는 정렬 규칙 utf8mb4_0900_ai_ci 가 이미 무시한다.
-- 희망 도서의 소장 확인·중복 확인, 구비 트리거, 재고 확인이 모두 이 기준을 쓴다.
CREATE FUNCTION SameBook(p_title1 varchar(255), p_author1 varchar(255),
                         p_title2 varchar(255), p_author2 varchar(255))
RETURNS boolean
DETERMINISTIC NO SQL
BEGIN
  RETURN REPLACE(p_title1, ' ', '') = REPLACE(p_title2, ' ', '')
     AND (p_author1 IS NULL OR p_author2 IS NULL
          OR REPLACE(p_author1, ' ', '') = REPLACE(p_author2, ' ', ''));
END //

-- [2단계-나] 희망 도서 구비 확인 (리포트의 희망 도서 트리거).
-- 새 도서와 같은 도서(SameBook)인 대기 중 신청을 구비 완료로 바꾼다.
-- 리포트는 신청을 삭제했지만, 신청한 회원이 결과를 볼 수 있도록 상태만 바꾼다.
CREATE TRIGGER trg_books_after_insert
AFTER INSERT ON books
FOR EACH ROW
BEGIN
  IF NEW.Title IS NOT NULL THEN
    UPDATE desiredbooks
       SET Status = 'ACQUIRED', BookID = NEW.BookID, ProcessedDate = CURDATE()
     WHERE Status = 'REQUESTED'
       AND SameBook(Title, Author, NEW.Title, NEW.Author);
  END IF;
END //

-- [2단계-나] 도서 재고 확인 (리포트의 CheckBookStock).
-- 같은 도서(SameBook) 중 지금 대출 가능한 권수. 저자를 NULL 로 주면 도서명만 본다.
CREATE FUNCTION CheckBookStock(p_title varchar(255), p_author varchar(255))
RETURNS int
READS SQL DATA
BEGIN
  RETURN (SELECT COUNT(*) FROM books b
           WHERE SameBook(b.Title, b.Author, p_title, p_author)
             AND NOT EXISTS (SELECT 1 FROM borrowedbooks x WHERE x.BookID = b.BookID)
             AND NOT EXISTS (SELECT 1 FROM unborrowablebooks x WHERE x.BookID = b.BookID)
             AND NOT EXISTS (SELECT 1 FROM lostbooks x WHERE x.BookID = b.BookID));
END //

-- [2단계-나] 최근 p_months 개월 최다 대출 도서 (리포트의 "최근 3달간 최다 대출 도서 검색").
-- 반납된 대출(loanhistory)과 대출 중(borrowedbooks)을 함께 센다. 같은 서명의 여러 권은 하나로 묶는다.
CREATE PROCEDURE TopBorrowedBooks(IN p_months int, IN p_limit int)
BEGIN
  SELECT MIN(b.BookID) AS BookID, b.Title, b.Author, COUNT(*) AS LoanCount
    FROM (SELECT BookID FROM loanhistory WHERE BorrowDate >= CURDATE() - INTERVAL p_months MONTH
          UNION ALL
          SELECT BookID FROM borrowedbooks WHERE BorrowDate >= CURDATE() - INTERVAL p_months MONTH) x
    JOIN books b ON b.BookID = x.BookID
   GROUP BY b.Title, b.Author
   ORDER BY LoanCount DESC, b.Title
   LIMIT p_limit;
END //

-- [3단계-가] 리포트 "도서관 시설 이용시간 종료 시 테이블 업데이트".
-- 이용 시간이 끝난 좌석을 occupiedrooms 에서 빼고, 시작 시각이 된 예약을 넣는다.
-- 지금 시각은 자바가 넘긴다 (테스트에서 시각을 고정하려고).
CREATE PROCEDURE RefreshSeats(IN p_now datetime)
BEGIN
  DELETE o FROM occupiedrooms o
    JOIN roomreservation r ON r.ReservationID = o.ReservationID
   WHERE r.EndTime <= p_now OR r.StartTime > p_now;
  INSERT INTO occupiedrooms (FacilityID, SeatNumber, MemberID, ReservationID, StartTime, EndTime)
  SELECT r.FacilityID, r.DeskNumber, r.MemberID, r.ReservationID, r.StartTime, r.EndTime
    FROM roomreservation r
   WHERE r.StartTime <= p_now AND r.EndTime > p_now
     AND NOT EXISTS (SELECT 1 FROM occupiedrooms o
                      WHERE o.FacilityID = r.FacilityID AND o.SeatNumber = r.DeskNumber);
END //

-- 좌석 이용이 시작되거나 끝나면 열람실의 빈 좌석 수를 맞춘다.
CREATE TRIGGER trg_occupiedrooms_after_insert
AFTER INSERT ON occupiedrooms
FOR EACH ROW
BEGIN
  UPDATE availablerooms SET AvailableSeats = AvailableSeats - 1 WHERE FacilityID = NEW.FacilityID;
END //

CREATE TRIGGER trg_occupiedrooms_after_delete
AFTER DELETE ON occupiedrooms
FOR EACH ROW
BEGIN
  UPDATE availablerooms SET AvailableSeats = AvailableSeats + 1 WHERE FacilityID = OLD.FacilityID;
END //

-- [4단계-가] 행사 정원이 찼으면 신청을 막는다. 서비스가 먼저 검사하지만 SQL 로 직접 넣는 경우까지 막는 안전장치.
CREATE TRIGGER trg_eventapplications_before_insert
BEFORE INSERT ON eventapplications
FOR EACH ROW
BEGIN
  DECLARE v_capacity int;
  SELECT NumberOfPeople INTO v_capacity FROM events WHERE EventID = NEW.EventID;
  IF v_capacity IS NOT NULL
     AND (SELECT COUNT(*) FROM eventapplications WHERE EventID = NEW.EventID) >= v_capacity THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '행사 정원이 찼습니다.';
  END IF;
END //

-- [4단계-나] 같은 직원의 휴가 기간이 겹치면 막는다. 서비스가 먼저 검사하지만 SQL 로 직접 넣는 경우까지 막는 안전장치.
CREATE TRIGGER trg_vacation_before_insert
BEFORE INSERT ON employeevacationusage
FOR EACH ROW
BEGIN
  IF EXISTS (SELECT 1 FROM employeevacationusage
             WHERE EmployeeID = NEW.EmployeeID
               AND VacationStartDate <= NEW.VacationEndDate
               AND VacationEndDate >= NEW.VacationStartDate) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '휴가 기간이 겹칩니다.';
  END IF;
END //

DELIMITER ;
