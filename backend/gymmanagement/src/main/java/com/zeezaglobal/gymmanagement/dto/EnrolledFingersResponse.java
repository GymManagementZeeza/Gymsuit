package com.zeezaglobal.gymmanagement.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The fingers a device holds for a member (ZKTeco finger numbers 0-9).
 * checking: a fresh check is waiting for the device. checkedAt: when the device last answered one; null if never.
 */
public record EnrolledFingersResponse(List<Integer> fingerIds, boolean checking, LocalDateTime checkedAt) {
}
