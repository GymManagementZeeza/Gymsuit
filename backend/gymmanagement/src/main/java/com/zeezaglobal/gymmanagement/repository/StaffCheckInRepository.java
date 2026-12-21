package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.dto.StaffKind;
import com.zeezaglobal.gymmanagement.entity.StaffCheckIn;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface StaffCheckInRepository extends JpaRepository<StaffCheckIn, Long> {

    Optional<StaffCheckIn> findFirstByGymIdAndKindAndStaffIdOrderByCheckInTimeDesc(
            Long gymId, StaffKind kind, Long staffId);

    List<StaffCheckIn> findAllByGymIdAndCheckOutTimeIsNullAndCheckInTimeAfterOrderByCheckInTimeAsc(
            Long gymId, LocalDateTime after);

    List<StaffCheckIn> findAllByGymIdAndCheckInTimeGreaterThanEqualAndCheckInTimeLessThanOrderByCheckInTimeAsc(
            Long gymId, LocalDateTime from, LocalDateTime to);
}
