package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.DeviceFingerprint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeviceFingerprintRepository extends JpaRepository<DeviceFingerprint, Long> {

    List<DeviceFingerprint> findAllByDeviceIdAndMemberId(Long deviceId, Long memberId);

    Optional<DeviceFingerprint> findByDeviceIdAndMemberIdAndFingerId(Long deviceId, Long memberId, int fingerId);

    void deleteAllByDeviceId(Long deviceId);
}
