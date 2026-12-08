-- MySQL dump 10.13  Distrib 8.0.33, for Win64 (x86_64)
--
-- Host: localhost    Database: librarydb
-- ------------------------------------------------------
-- Server version	8.0.33

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Table structure for table `availablerooms`
--

DROP TABLE IF EXISTS `availablerooms`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `availablerooms` (
  `FacilityID` int NOT NULL,
  `RoomName` varchar(255) DEFAULT NULL,
  `TotalSeats` int DEFAULT NULL,
  `AvailableSeats` int DEFAULT NULL,
  `SeatNumber` int DEFAULT NULL,
  PRIMARY KEY (`FacilityID`),
  CONSTRAINT `availablerooms_ibfk_1` FOREIGN KEY (`FacilityID`) REFERENCES `libraryfacilities` (`FacilityID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `bookclassification`
--

DROP TABLE IF EXISTS `bookclassification`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bookclassification` (
  `BookID` varchar(255) NOT NULL,
  `ClassificationName` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`BookID`),
  CONSTRAINT `bookclassification_ibfk_1` FOREIGN KEY (`BookID`) REFERENCES `books` (`BookID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `bookgenres`
--

DROP TABLE IF EXISTS `bookgenres`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bookgenres` (
  `GenreID` int NOT NULL,
  `GenreName` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`GenreID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `books`
--

DROP TABLE IF EXISTS `books`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `books` (
  `BookID` varchar(255) NOT NULL,
  `ISBN` int DEFAULT NULL,
  `Title` varchar(255) DEFAULT NULL,
  `Author` varchar(255) DEFAULT NULL,
  `Publisher` varchar(255) DEFAULT NULL,
  `StorageRoom` varchar(255) DEFAULT NULL,
  `GenreID` int DEFAULT NULL,
  PRIMARY KEY (`BookID`),
  KEY `GenreID` (`GenreID`),
  CONSTRAINT `books_ibfk_1` FOREIGN KEY (`GenreID`) REFERENCES `bookgenres` (`GenreID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `borrowedbooks`
--

DROP TABLE IF EXISTS `borrowedbooks`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `borrowedbooks` (
  `BookID` varchar(255) NOT NULL,
  `BorrowDate` date DEFAULT NULL,
  `DueDate` date DEFAULT NULL,
  `MemberID` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`BookID`),
  KEY `MemberID` (`MemberID`),
  CONSTRAINT `borrowedbooks_ibfk_1` FOREIGN KEY (`BookID`) REFERENCES `books` (`BookID`),
  CONSTRAINT `MemberID` FOREIGN KEY (`MemberID`) REFERENCES `members` (`MemberID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `departments`
--

DROP TABLE IF EXISTS `departments`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `departments` (
  `DepartmentID` int NOT NULL,
  `DepartmentName` varchar(255) DEFAULT NULL,
  `DepartmentLocation` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`DepartmentID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `desiredbooks`
--

DROP TABLE IF EXISTS `desiredbooks`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `desiredbooks` (
  `MemberID` varchar(255) NOT NULL,
  `Title` varchar(255) DEFAULT NULL,
  `Author` varchar(255) DEFAULT NULL,
  `Publisher` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`MemberID`),
  CONSTRAINT `desiredbooks_ibfk_1` FOREIGN KEY (`MemberID`) REFERENCES `members` (`MemberID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `donatedbooks`
--

DROP TABLE IF EXISTS `donatedbooks`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `donatedbooks` (
  `BookID` varchar(255) NOT NULL,
  `DonorID` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`BookID`),
  KEY `donatedbooks_ibfk_1` (`DonorID`),
  CONSTRAINT `donatedbooks_ibfk_1` FOREIGN KEY (`DonorID`) REFERENCES `members` (`MemberID`),
  CONSTRAINT `donatedbooks_ibfk_2` FOREIGN KEY (`BookID`) REFERENCES `books` (`BookID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `employees`
--

DROP TABLE IF EXISTS `employees`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `employees` (
  `EmployeeID` int NOT NULL,
  `EmployeeName` varchar(255) DEFAULT NULL,
  `DepartmentID` int DEFAULT NULL,
  `Salary` decimal(10,2) DEFAULT NULL,
  PRIMARY KEY (`EmployeeID`),
  KEY `DepartmentID` (`DepartmentID`),
  CONSTRAINT `employees_ibfk_1` FOREIGN KEY (`DepartmentID`) REFERENCES `departments` (`DepartmentID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `employeevacationusage`
--

DROP TABLE IF EXISTS `employeevacationusage`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `employeevacationusage` (
  `EmployeeID` int DEFAULT NULL,
  `VacationStartDate` date DEFAULT NULL,
  `VacationEndDate` date DEFAULT NULL,
  `VacationReason` varchar(255) DEFAULT NULL,
  `VacationDays` int DEFAULT NULL,
  KEY `EmployeeID` (`EmployeeID`),
  CONSTRAINT `employeevacationusage_ibfk_1` FOREIGN KEY (`EmployeeID`) REFERENCES `employees` (`EmployeeID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `events`
--

DROP TABLE IF EXISTS `events`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `events` (
  `EventID` int NOT NULL,
  `EventName` varchar(255) DEFAULT NULL,
  `EventTypeID` int DEFAULT NULL,
  `Schedule` date DEFAULT NULL,
  `RegistrationPeriod` date DEFAULT NULL,
  `NumberOfPeople` int DEFAULT NULL,
  PRIMARY KEY (`EventID`),
  KEY `EventTypeID` (`EventTypeID`),
  CONSTRAINT `events_ibfk_1` FOREIGN KEY (`EventTypeID`) REFERENCES `eventtypes` (`EventTypeID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `eventtypes`
--

DROP TABLE IF EXISTS `eventtypes`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `eventtypes` (
  `EventTypeID` int NOT NULL,
  `EventTypeName` varchar(255) DEFAULT NULL,
  `ParticipationCondition` varchar(255) DEFAULT NULL,
  `HoldingPeriod` date DEFAULT NULL,
  PRIMARY KEY (`EventTypeID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `latemembers`
--

DROP TABLE IF EXISTS `latemembers`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `latemembers` (
  `MemberID` varchar(255) NOT NULL,
  `PenaltyDueDate` date DEFAULT NULL,
  PRIMARY KEY (`MemberID`),
  CONSTRAINT `latemembers_ibfk_1` FOREIGN KEY (`MemberID`) REFERENCES `members` (`MemberID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `libraryfacilities`
--

DROP TABLE IF EXISTS `libraryfacilities`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `libraryfacilities` (
  `FacilityID` int NOT NULL,
  `FacilityName` varchar(255) DEFAULT NULL,
  `ManagerID` int DEFAULT NULL,
  `Location` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`FacilityID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `lostbooks`
--

DROP TABLE IF EXISTS `lostbooks`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `lostbooks` (
  `BookID` varchar(255) NOT NULL,
  `LostDate` date DEFAULT NULL,
  PRIMARY KEY (`BookID`),
  CONSTRAINT `lostbooks_ibfk_1` FOREIGN KEY (`BookID`) REFERENCES `books` (`BookID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `lostitems`
--

DROP TABLE IF EXISTS `lostitems`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `lostitems` (
  `LostItemID` int NOT NULL,
  `Type` varchar(255) DEFAULT NULL,
  `FoundLocation` varchar(255) DEFAULT NULL,
  `FoundDate` date DEFAULT NULL,
  PRIMARY KEY (`LostItemID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `managers`
--

DROP TABLE IF EXISTS `managers`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `managers` (
  `EmployeeID` int NOT NULL,
  `WorkerID` int NOT NULL,
  PRIMARY KEY (`EmployeeID`,`WorkerID`),
  KEY `PublicServiceWorkerID` (`WorkerID`),
  CONSTRAINT `managers_ibfk_1` FOREIGN KEY (`EmployeeID`) REFERENCES `employees` (`EmployeeID`),
  CONSTRAINT `managers_ibfk_2` FOREIGN KEY (`WorkerID`) REFERENCES `publicserviceworkers` (`WorkerID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `media`
--

DROP TABLE IF EXISTS `media`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `media` (
  `MediaID` int NOT NULL,
  `MediaType` varchar(255) DEFAULT NULL,
  `MediaTitle` varchar(255) DEFAULT NULL,
  `MediaAuthor` varchar(255) DEFAULT NULL,
  `StorageLocation` varchar(255) DEFAULT NULL,
  `RegistrationDate` date DEFAULT NULL,
  PRIMARY KEY (`MediaID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `mediareservation`
--

DROP TABLE IF EXISTS `mediareservation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mediareservation` (
  `MemberID` varchar(255) NOT NULL,
  `MediaID` int NOT NULL,
  `StartTime` datetime DEFAULT NULL,
  `EndTime` datetime DEFAULT NULL,
  PRIMARY KEY (`MemberID`,`MediaID`),
  KEY `MediaID` (`MediaID`),
  CONSTRAINT `mediareservation_ibfk_1` FOREIGN KEY (`MemberID`) REFERENCES `members` (`MemberID`),
  CONSTRAINT `mediareservation_ibfk_2` FOREIGN KEY (`MediaID`) REFERENCES `media` (`MediaID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `mediaseatreservation`
--

DROP TABLE IF EXISTS `mediaseatreservation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mediaseatreservation` (
  `MemberID` varchar(255) NOT NULL,
  `MediaRoomSeatNumber` int NOT NULL,
  `MaterialRoomLocation` varchar(255) DEFAULT NULL,
  `StartTime` time DEFAULT NULL,
  `EndTime` time DEFAULT NULL,
  PRIMARY KEY (`MemberID`,`MediaRoomSeatNumber`),
  KEY `MediaRoomSeatNumber` (`MediaRoomSeatNumber`),
  CONSTRAINT `mediaseatreservation_ibfk_1` FOREIGN KEY (`MemberID`) REFERENCES `members` (`MemberID`),
  CONSTRAINT `mediaseatreservation_ibfk_2` FOREIGN KEY (`MediaRoomSeatNumber`) REFERENCES `mediauseseat` (`MediaRoomSeatNumber`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `mediauseseat`
--

DROP TABLE IF EXISTS `mediauseseat`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mediauseseat` (
  `MediaRoomSeatNumber` int NOT NULL,
  `MaterialRoomLocation` varchar(255) DEFAULT NULL,
  `MediaType` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`MediaRoomSeatNumber`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `members`
--

DROP TABLE IF EXISTS `members`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `members` (
  `MemberID` varchar(255) NOT NULL,
  `MemberName` varchar(255) DEFAULT NULL,
  `PhoneNumber` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`MemberID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `occupiedrooms`
--

DROP TABLE IF EXISTS `occupiedrooms`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `occupiedrooms` (
  `MemberID` varchar(255) NOT NULL,
  `RoomName` varchar(255) NOT NULL,
  `SeatNumber` int NOT NULL,
  `StartTime` datetime DEFAULT NULL,
  `EndTime` datetime DEFAULT NULL,
  PRIMARY KEY (`MemberID`,`RoomName`,`SeatNumber`),
  CONSTRAINT `occupiedrooms_ibfk_1` FOREIGN KEY (`MemberID`) REFERENCES `members` (`MemberID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `publicserviceworkers`
--

DROP TABLE IF EXISTS `publicserviceworkers`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `publicserviceworkers` (
  `WorkerID` int NOT NULL,
  `PublicServiceWorkerName` varchar(255) DEFAULT NULL,
  `Department` varchar(255) DEFAULT NULL,
  `PhoneNumber` varchar(255) DEFAULT NULL,
  `WorkingHours` time DEFAULT NULL,
  `ServicePeriod` date DEFAULT NULL,
  `EmployeeID` int DEFAULT NULL,
  PRIMARY KEY (`WorkerID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `recommendedbooks`
--

DROP TABLE IF EXISTS `recommendedbooks`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `recommendedbooks` (
  `BookID` varchar(255) NOT NULL,
  `Title` varchar(255) DEFAULT NULL,
  `Author` varchar(255) DEFAULT NULL,
  `EmployeeID` int DEFAULT NULL,
  PRIMARY KEY (`BookID`),
  KEY `EmployeeID` (`EmployeeID`),
  CONSTRAINT `recommendedbooks_ibfk_1` FOREIGN KEY (`BookID`) REFERENCES `books` (`BookID`),
  CONSTRAINT `recommendedbooks_ibfk_2` FOREIGN KEY (`EmployeeID`) REFERENCES `employees` (`EmployeeID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `roomreservation`
--

DROP TABLE IF EXISTS `roomreservation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `roomreservation` (
  `MemberID` varchar(255) NOT NULL,
  `DeskNumber` int NOT NULL,
  `RoomLocation` varchar(255) DEFAULT NULL,
  `StartTime` datetime DEFAULT NULL,
  `EndTime` datetime DEFAULT NULL,
  PRIMARY KEY (`MemberID`,`DeskNumber`),
  CONSTRAINT `roomreservation_ibfk_1` FOREIGN KEY (`MemberID`) REFERENCES `members` (`MemberID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `teamroom`
--

DROP TABLE IF EXISTS `teamroom`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `teamroom` (
  `TeamRoomID` int NOT NULL,
  `TeamRoomName` varchar(255) DEFAULT NULL,
  `AvailableSeats` int DEFAULT NULL,
  `ReservationAvailable` tinyint(1) DEFAULT NULL,
  PRIMARY KEY (`TeamRoomID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `teamroomreservation`
--

DROP TABLE IF EXISTS `teamroomreservation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `teamroomreservation` (
  `TeamRoomID` int NOT NULL,
  `MemberID` varchar(255) NOT NULL,
  `ReservationDate` date DEFAULT NULL,
  `EndTime` datetime DEFAULT NULL,
  PRIMARY KEY (`TeamRoomID`,`MemberID`),
  KEY `teamroomreservation_ibfk_1` (`MemberID`),
  CONSTRAINT `teamroomreservation_ibfk_1` FOREIGN KEY (`MemberID`) REFERENCES `members` (`MemberID`),
  CONSTRAINT `teamroomreservation_ibfk_2` FOREIGN KEY (`TeamRoomID`) REFERENCES `teamroom` (`TeamRoomID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `unborrowablebooks`
--

DROP TABLE IF EXISTS `unborrowablebooks`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `unborrowablebooks` (
  `BookID` varchar(255) NOT NULL,
  `Reason` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`BookID`),
  CONSTRAINT `unborrowablebooks_ibfk_1` FOREIGN KEY (`BookID`) REFERENCES `books` (`BookID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `unreturnedbooks`
--

DROP TABLE IF EXISTS `unreturnedbooks`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `unreturnedbooks` (
  `MemberID` varchar(255) DEFAULT NULL,
  `BookID` varchar(255) NOT NULL,
  `DueDate` date DEFAULT NULL,
  PRIMARY KEY (`BookID`),
  KEY `unreturnedbooks_ibfk_1` (`MemberID`),
  CONSTRAINT `unreturnedbooks_ibfk_1` FOREIGN KEY (`MemberID`) REFERENCES `members` (`MemberID`),
  CONSTRAINT `unreturnedbooks_ibfk_2` FOREIGN KEY (`BookID`) REFERENCES `books` (`BookID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `volunteer`
--

DROP TABLE IF EXISTS `volunteer`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `volunteer` (
  `VolunteerName` varchar(255) DEFAULT NULL,
  `Department` varchar(255) DEFAULT NULL,
  `PhoneNumber` varchar(255) DEFAULT NULL,
  `VolunteerDate` datetime DEFAULT NULL,
  `RecognizedHours` time DEFAULT NULL,
  `Manager` int DEFAULT NULL,
  `WorkerID` int NOT NULL,
  PRIMARY KEY (`WorkerID`),
  KEY `Manager` (`Manager`),
  CONSTRAINT `volunteer_ibfk_1` FOREIGN KEY (`Manager`) REFERENCES `employees` (`EmployeeID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2023-12-13 16:34:09
