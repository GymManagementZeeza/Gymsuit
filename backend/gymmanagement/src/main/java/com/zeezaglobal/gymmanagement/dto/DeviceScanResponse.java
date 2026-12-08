package com.zeezaglobal.gymmanagement.dto;

import com.zeezaglobal.gymmanagement.entity.DevicePunch;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A recent scan; memberId is null when the device's user ID matched nobody in the gym. */
public record DeviceScanResponse(
        Long id, String pin, Long memberId, LocalDateTime time, String membershipIssue, LocalDate planEndedOn) {
    public static DeviceScanResponse fromEntity(DevicePunch punch) {
        return new DeviceScanResponse(punch.getId(), punch.getPin(), punch.getMemberId(), punch.getPunchTime(),
                punch.getMembershipIssue(), punch.getPlanEndedOn());
    }
}
