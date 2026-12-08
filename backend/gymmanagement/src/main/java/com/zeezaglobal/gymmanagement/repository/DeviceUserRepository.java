package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.DeviceUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeviceUserRepository extends JpaRepository<DeviceUser, Long> {

    List<DeviceUser> findAllByDeviceId(Long deviceId);

    Optional<DeviceUser> findByDeviceIdAndMemberId(Long deviceId, Long memberId);
}
