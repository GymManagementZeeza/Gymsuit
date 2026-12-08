package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.DeviceCommand;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeviceCommandRepository extends JpaRepository<DeviceCommand, Long> {

    List<DeviceCommand> findAllByDeviceIdAndDoneAtIsNullOrderByIdAsc(Long deviceId);

    List<DeviceCommand> findAllByDeviceIdAndMemberIdOrderByIdAsc(Long deviceId, Long memberId);

    void deleteAllByDeviceId(Long deviceId);
}
