package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.DevicePunch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface DevicePunchRepository extends JpaRepository<DevicePunch, Long> {

    boolean existsByDeviceIdAndPinAndPunchTime(Long deviceId, String pin, LocalDateTime punchTime);

    List<DevicePunch> findTop20ByDeviceIdInOrderByPunchTimeDesc(Collection<Long> deviceIds);

    boolean existsByMemberIdAndMembershipIssueNotNullAndPunchTimeBetween(
            Long memberId, LocalDateTime from, LocalDateTime to);

    List<DevicePunch> findAllByDeviceIdInAndMembershipIssueNotNullAndPunchTimeAfterOrderByPunchTimeDesc(
            Collection<Long> deviceIds, LocalDateTime after);

    @org.springframework.data.jpa.repository.Query(
            "select distinct p.memberId from DevicePunch p where p.deviceId = :deviceId and p.memberId is not null")
    List<Long> findMemberIdsByDeviceId(@org.springframework.data.repository.query.Param("deviceId") Long deviceId);

    void deleteAllByDeviceId(Long deviceId);
}
