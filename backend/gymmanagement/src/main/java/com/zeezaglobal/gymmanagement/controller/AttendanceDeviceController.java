package com.zeezaglobal.gymmanagement.controller;

import com.zeezaglobal.gymmanagement.dto.AttendanceDeviceRequest;
import com.zeezaglobal.gymmanagement.dto.AttendanceDeviceResponse;
import com.zeezaglobal.gymmanagement.dto.DeviceScanResponse;
import com.zeezaglobal.gymmanagement.service.AttendanceDeviceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/gyms/{gymId}/attendance-devices")
@RequiredArgsConstructor
public class AttendanceDeviceController {

    private final AttendanceDeviceService deviceService;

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

    @DeleteMapping("/{deviceId}")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public ResponseEntity<Void> remove(@PathVariable Long gymId, @PathVariable Long deviceId) {
        deviceService.remove(gymId, deviceId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/scans")
    @PreAuthorize("@security.canManageGymCheckIns(#gymId)")
    public List<DeviceScanResponse> recentScans(@PathVariable Long gymId) {
        return deviceService.recentScans(gymId);
    }
}
