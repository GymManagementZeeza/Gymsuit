package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.AttendanceDeviceRequest;
import com.zeezaglobal.gymmanagement.dto.AttendanceDeviceResponse;
import com.zeezaglobal.gymmanagement.dto.DeviceScanResponse;
import com.zeezaglobal.gymmanagement.entity.AttendanceDevice;
import com.zeezaglobal.gymmanagement.exception.ConflictException;
import com.zeezaglobal.gymmanagement.exception.ResourceNotFoundException;
import com.zeezaglobal.gymmanagement.repository.AttendanceDeviceRepository;
import com.zeezaglobal.gymmanagement.repository.DevicePunchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AttendanceDeviceService {

    private final AttendanceDeviceRepository deviceRepository;
    private final DevicePunchRepository punchRepository;
    private final GymService gymService;

    public List<AttendanceDeviceResponse> list(Long gymId) {
        return deviceRepository.findAllByGymIdOrderByIdAsc(gymId).stream()
                .map(AttendanceDeviceResponse::fromEntity)
                .toList();
    }

    public AttendanceDeviceResponse register(Long gymId, AttendanceDeviceRequest request) {
        var gym = gymService.getGymOrThrow(gymId);
        if (deviceRepository.findBySerialNumber(request.serialNumber()).isPresent()) {
            throw new ConflictException("That serial number is already registered");
        }
        AttendanceDevice device = new AttendanceDevice();
        device.setGym(gym);
        device.setSerialNumber(request.serialNumber());
        device.setName(request.name());
        device.setCreatedAt(LocalDateTime.now());
        return AttendanceDeviceResponse.fromEntity(deviceRepository.save(device));
    }

    @Transactional
    public void remove(Long gymId, Long deviceId) {
        AttendanceDevice device = deviceRepository.findByIdAndGymId(deviceId, gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + deviceId));
        punchRepository.deleteAllByDeviceId(device.getId());
        deviceRepository.delete(device);
    }

    @Transactional
    public void removeAll(Long gymId) {
        deviceRepository.findAllByGymIdOrderByIdAsc(gymId).forEach(device -> remove(gymId, device.getId()));
    }

    public List<DeviceScanResponse> recentScans(Long gymId) {
        List<Long> ids = deviceRepository.findAllByGymIdOrderByIdAsc(gymId).stream()
                .map(AttendanceDevice::getId)
                .toList();
        return punchRepository.findTop20ByDeviceIdInOrderByPunchTimeDesc(ids).stream()
                .map(DeviceScanResponse::fromEntity)
                .toList();
    }
}
