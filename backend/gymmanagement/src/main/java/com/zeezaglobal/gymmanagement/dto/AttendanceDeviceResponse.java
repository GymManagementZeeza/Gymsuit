package com.zeezaglobal.gymmanagement.dto;

import com.zeezaglobal.gymmanagement.entity.AttendanceDevice;

import java.time.LocalDateTime;

public record AttendanceDeviceResponse(
        Long id, String serialNumber, String name, LocalDateTime lastSeenAt, String blockingMode, Long testMemberId,
        String greetingMode, Long greetingTestMemberId) {
    public static AttendanceDeviceResponse fromEntity(AttendanceDevice device) {
        return new AttendanceDeviceResponse(
                device.getId(), device.getSerialNumber(), device.getName(), device.getLastSeenAt(),
                device.getBlockingMode() == null ? "OFF" : device.getBlockingMode(), device.getTestMemberId(),
                device.getGreetingMode() == null ? "OFF" : device.getGreetingMode(), device.getGreetingTestMemberId());
    }
}
