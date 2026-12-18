package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.AttendanceDeviceRequest;
import com.zeezaglobal.gymmanagement.dto.AttendanceDeviceResponse;
import com.zeezaglobal.gymmanagement.dto.DeviceScanResponse;
import com.zeezaglobal.gymmanagement.entity.AttendanceDevice;
import com.zeezaglobal.gymmanagement.dto.DoorBlockingRequest;
import com.zeezaglobal.gymmanagement.dto.DoorStatusResponse;
import com.zeezaglobal.gymmanagement.entity.DeviceUser;
import com.zeezaglobal.gymmanagement.entity.SubscriptionStatus;
import com.zeezaglobal.gymmanagement.exception.BadRequestException;
import com.zeezaglobal.gymmanagement.repository.DeviceUserRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceFingerprintRepository;
import com.zeezaglobal.gymmanagement.repository.EnrolledFingerRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceCommandRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceGreetingRepository;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import com.zeezaglobal.gymmanagement.repository.MemberSubscriptionRepository;
import com.zeezaglobal.gymmanagement.exception.ConflictException;
import com.zeezaglobal.gymmanagement.exception.ResourceNotFoundException;
import com.zeezaglobal.gymmanagement.repository.AttendanceDeviceRepository;
import com.zeezaglobal.gymmanagement.repository.DevicePunchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AttendanceDeviceService {

    private final AttendanceDeviceRepository deviceRepository;
    private final DevicePunchRepository punchRepository;
    private final GymService gymService;
    private final DeviceUserRepository deviceUserRepository;
    private final DeviceFingerprintRepository fingerprintRepository;
    private final EnrolledFingerRepository enrolledFingerRepository;
    private final DeviceCommandRepository commandRepository;
    private final DeviceGreetingRepository greetingRepository;
    private final MemberRepository memberRepository;
    private final MemberSubscriptionRepository subscriptionRepository;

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
    public void remove(Long gymId, Long deviceId, boolean force) {
        AttendanceDevice device = getOrThrow(gymId, deviceId);
        // Removing the device would throw away the only copy of blocked members' fingerprints.
        boolean holdsMembers = deviceUserRepository.findAllByDeviceId(deviceId).stream()
                .anyMatch(user -> user.getState() == DeviceUser.State.BLOCKED
                        || user.getState() == DeviceUser.State.RESTORING);
        // force is for a device that is broken or gone, where nothing can be restored anyway.
        if (holdsMembers && !force) {
            throw new ConflictException("Turn door blocking off and wait for members to be restored first");
        }
        delete(device);
    }

    /** For deleting a whole gym, where nothing is left to restore. */
    @Transactional
    public void removeAll(Long gymId) {
        deviceRepository.findAllByGymIdOrderByIdAsc(gymId).forEach(this::delete);
    }

    private void delete(AttendanceDevice device) {
        commandRepository.deleteAllByDeviceId(device.getId());
        greetingRepository.deleteAll(greetingRepository.findAllByDeviceId(device.getId()));
        fingerprintRepository.deleteAllByDeviceId(device.getId());
        enrolledFingerRepository.deleteAllByDeviceId(device.getId());
        deviceUserRepository.deleteAll(deviceUserRepository.findAllByDeviceId(device.getId()));
        punchRepository.deleteAllByDeviceId(device.getId());
        deviceRepository.delete(device);
    }

    public AttendanceDeviceResponse setBlocking(Long gymId, Long deviceId, DoorBlockingRequest request) {
        AttendanceDevice device = getOrThrow(gymId, deviceId);
        if (request.mode().equals("TEST") && (request.testMemberId() == null
                || memberRepository.findByIdAndGymId(request.testMemberId(), gymId).isEmpty())) {
            throw new BadRequestException("Enter the member ID of a member in this gym to test with");
        }
        device.setBlockingMode(request.mode());
        device.setTestMemberId(request.mode().equals("TEST") ? request.testMemberId() : null);
        return AttendanceDeviceResponse.fromEntity(deviceRepository.save(device));
    }

    public AttendanceDeviceResponse setGreetings(Long gymId, Long deviceId, DoorBlockingRequest request) {
        AttendanceDevice device = getOrThrow(gymId, deviceId);
        if (request.mode().equals("TEST") && (request.testMemberId() == null
                || memberRepository.findByIdAndGymId(request.testMemberId(), gymId).isEmpty())) {
            throw new BadRequestException("Enter the member ID of a member in this gym to test with");
        }
        device.setGreetingMode(request.mode());
        device.setGreetingTestMemberId(request.mode().equals("TEST") ? request.testMemberId() : null);
        return AttendanceDeviceResponse.fromEntity(deviceRepository.save(device));
    }

    public DoorStatusResponse doorStatus(Long gymId) {
        LocalDate today = LocalDate.now();
        long paidUp = subscriptionRepository.findAllByGymIdAndStatus(gymId, SubscriptionStatus.ACTIVE).stream()
                .filter(s -> s.getCurrentPeriodEnd() == null || !s.getCurrentPeriodEnd().isBefore(today))
                .map(s -> s.getMember().getId())
                .distinct()
                .count();
        int total = memberRepository.findAllByGymId(gymId).size();
        List<DoorStatusResponse.Entry> entries = deviceIds(gymId).stream()
                .flatMap(id -> deviceUserRepository.findAllByDeviceId(id).stream())
                .map(u -> new DoorStatusResponse.Entry(
                        u.getDeviceId(), u.getMemberId(), u.getState().name(), u.getNote()))
                .toList();
        return new DoorStatusResponse(total, (int) Math.max(0, total - paidUp), entries);
    }

    private AttendanceDevice getOrThrow(Long gymId, Long deviceId) {
        return deviceRepository.findByIdAndGymId(deviceId, gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + deviceId));
    }

    public List<DeviceScanResponse> recentScans(Long gymId) {
        return punchRepository.findTop20ByDeviceIdInOrderByPunchTimeDesc(deviceIds(gymId)).stream()
                .map(DeviceScanResponse::fromEntity)
                .toList();
    }

    /** Today's scans by members without a paid-up plan, newest first. */
    public List<DeviceScanResponse> todaysAlerts(Long gymId) {
        return punchRepository.findAllByDeviceIdInAndMembershipIssueNotNullAndPunchTimeAfterOrderByPunchTimeDesc(
                        deviceIds(gymId), LocalDate.now().atStartOfDay()).stream()
                .map(DeviceScanResponse::fromEntity)
                .toList();
    }

    private List<Long> deviceIds(Long gymId) {
        return deviceRepository.findAllByGymIdOrderByIdAsc(gymId).stream()
                .map(AttendanceDevice::getId)
                .toList();
    }
}
