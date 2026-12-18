package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.EnrolledFinger;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EnrolledFingerRepository extends JpaRepository<EnrolledFinger, Long> {
    List<EnrolledFinger> findAllByDeviceIdAndMemberId(Long deviceId, Long memberId);

    Optional<EnrolledFinger> findByDeviceIdAndMemberIdAndFingerId(Long deviceId, Long memberId, int fingerId);

    void deleteAllByDeviceId(Long deviceId);
}
