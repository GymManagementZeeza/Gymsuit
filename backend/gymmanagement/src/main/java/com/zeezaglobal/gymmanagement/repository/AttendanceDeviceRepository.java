package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.AttendanceDevice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AttendanceDeviceRepository extends JpaRepository<AttendanceDevice, Long> {

    Optional<AttendanceDevice> findBySerialNumber(String serialNumber);

    Optional<AttendanceDevice> findByIdAndGymId(Long id, Long gymId);

    List<AttendanceDevice> findAllByGymIdOrderByIdAsc(Long gymId);
}
