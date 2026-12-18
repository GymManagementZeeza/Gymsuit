package com.zeezaglobal.gymmanagement.controller;

import com.zeezaglobal.gymmanagement.dto.AttendanceDeviceRequest;
import com.zeezaglobal.gymmanagement.dto.AttendanceDeviceResponse;
import com.zeezaglobal.gymmanagement.dto.DeviceScanResponse;
import com.zeezaglobal.gymmanagement.dto.DoorBlockingRequest;
import com.zeezaglobal.gymmanagement.dto.DoorStatusResponse;
import com.zeezaglobal.gymmanagement.dto.EnrollmentRequest;
import com.zeezaglobal.gymmanagement.dto.EnrolledFingersResponse;
import com.zeezaglobal.gymmanagement.dto.EnrollmentResponse;
import com.zeezaglobal.gymmanagement.dto.StaffEnrollmentRequest;
import com.zeezaglobal.gymmanagement.dto.StaffKind;
import com.zeezaglobal.gymmanagement.service.AttendanceDeviceService;
import com.zeezaglobal.gymmanagement.service.DoorAccessService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/gyms/{gymId}/attendance-devices")
@RequiredArgsConstructor
public class AttendanceDeviceController {

    private final AttendanceDeviceService deviceService;
    private final DoorAccessService doorAccessService;

    @GetMapping
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public List<AttendanceDeviceResponse> list(@PathVariable Long gymId) {
        return deviceService.list(gymId);
    }

    @PostMapping
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public ResponseEntity<AttendanceDeviceResponse> register(
            @PathVariable Long gymId, @Valid @RequestBody AttendanceDeviceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(deviceService.register(gymId, request));
    }

    /** Forcing discards blocked members' fingerprint copies, so it takes the same right as blocking them. */
    @DeleteMapping("/{deviceId}")
    @PreAuthorize("#force ? @security.canManageGym(#gymId) : @security.canManageGymCheckIns(#gymId)")
    public ResponseEntity<Void> remove(@PathVariable Long gymId, @PathVariable Long deviceId,
                                       @RequestParam(name = "force", defaultValue = "false") boolean force) {
        deviceService.remove(gymId, deviceId, force);
        return ResponseEntity.noContent().build();
    }

    /** Cutting people off the door is an owner decision (or a manager trusted with settings). */
    @PutMapping("/{deviceId}/blocking")
    @PreAuthorize("@security.canManageGym(#gymId)")
    public AttendanceDeviceResponse setBlocking(@PathVariable Long gymId, @PathVariable Long deviceId,
                                                @Valid @RequestBody DoorBlockingRequest request) {
        return deviceService.setBlocking(gymId, deviceId, request);
    }

    /** "Welcome" and "Bye" on the device screen. */
    @PutMapping("/{deviceId}/greetings")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public AttendanceDeviceResponse setGreetings(@PathVariable Long gymId, @PathVariable Long deviceId,
                                                 @Valid @RequestBody DoorBlockingRequest request) {
        return deviceService.setGreetings(gymId, deviceId, request);
    }

    /** The person still places their finger on the device; this only starts it from the web. */
    @PostMapping("/{deviceId}/enrollments")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public EnrollmentResponse enroll(@PathVariable Long gymId, @PathVariable Long deviceId,
                                     @Valid @RequestBody EnrollmentRequest request) {
        return doorAccessService.enroll(gymId, deviceId, request);
    }

    @DeleteMapping("/{deviceId}/members/{memberId}/fingerprints")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public EnrollmentResponse deleteFingerprints(@PathVariable Long gymId, @PathVariable Long deviceId,
                                                 @PathVariable Long memberId) {
        return doorAccessService.deleteFingerprints(gymId, deviceId, memberId);
    }

    @GetMapping("/{deviceId}/members/{memberId}/fingers")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public EnrolledFingersResponse enrolledFingers(@PathVariable Long gymId, @PathVariable Long deviceId,
                                                   @PathVariable Long memberId) {
        return doorAccessService.enrolledFingers(gymId, deviceId, memberId);
    }

    /** Asks the device again; poll the GET until checking is false. */
    @PostMapping("/{deviceId}/members/{memberId}/fingers/check")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public EnrolledFingersResponse checkFingers(@PathVariable Long gymId, @PathVariable Long deviceId,
                                                @PathVariable Long memberId) {
        return doorAccessService.checkFingers(gymId, deviceId, memberId);
    }

    /** Staff (owner, managers, trainers) enroll the same way, with no plan or blocking restriction. */
    @PostMapping("/{deviceId}/staff/enrollments")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public EnrollmentResponse enrollStaff(@PathVariable Long gymId, @PathVariable Long deviceId,
                                          @Valid @RequestBody StaffEnrollmentRequest request) {
        return doorAccessService.enrollStaff(gymId, deviceId, request);
    }

    @DeleteMapping("/{deviceId}/staff/{kind}/{staffId}/fingerprints")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public EnrollmentResponse deleteStaffFingerprints(@PathVariable Long gymId, @PathVariable Long deviceId,
                                                      @PathVariable StaffKind kind, @PathVariable Long staffId) {
        return doorAccessService.deleteStaffFingerprints(gymId, deviceId, kind, staffId);
    }

    @GetMapping("/{deviceId}/staff/{kind}/{staffId}/fingers")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public EnrolledFingersResponse enrolledStaffFingers(@PathVariable Long gymId, @PathVariable Long deviceId,
                                                        @PathVariable StaffKind kind, @PathVariable Long staffId) {
        return doorAccessService.enrolledStaffFingers(gymId, deviceId, kind, staffId);
    }

    /** Asks the device again; poll the GET until checking is false. */
    @PostMapping("/{deviceId}/staff/{kind}/{staffId}/fingers/check")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public EnrolledFingersResponse checkStaffFingers(@PathVariable Long gymId, @PathVariable Long deviceId,
                                                     @PathVariable StaffKind kind, @PathVariable Long staffId) {
        return doorAccessService.checkStaffFingers(gymId, deviceId, kind, staffId);
    }

    @GetMapping("/{deviceId}/enrollments/{enrollmentId}")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public EnrollmentResponse enrollmentStatus(@PathVariable Long gymId, @PathVariable Long deviceId,
                                               @PathVariable Long enrollmentId) {
        return doorAccessService.enrollmentStatus(gymId, deviceId, enrollmentId);
    }

    @GetMapping("/door-status")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public DoorStatusResponse doorStatus(@PathVariable Long gymId) {
        return deviceService.doorStatus(gymId);
    }

    @GetMapping("/scans")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public List<DeviceScanResponse> recentScans(@PathVariable Long gymId) {
        return deviceService.recentScans(gymId);
    }

    @GetMapping("/alerts")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public List<DeviceScanResponse> todaysAlerts(@PathVariable Long gymId) {
        return deviceService.todaysAlerts(gymId);
    }
}
