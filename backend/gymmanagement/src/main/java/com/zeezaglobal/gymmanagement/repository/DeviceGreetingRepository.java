package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.DeviceGreeting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeviceGreetingRepository extends JpaRepository<DeviceGreeting, Long> {

    List<DeviceGreeting> findAllByDeviceId(Long deviceId);

    Optional<DeviceGreeting> findByDeviceIdAndMemberId(Long deviceId, Long memberId);
}
