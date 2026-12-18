package com.zeezaglobal.gymmanagement.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** fingerId follows the device numbering: 0-4 left little to thumb, 5-9 right thumb to little. */
public record StaffEnrollmentRequest(@NotNull StaffKind kind, @NotNull Long staffId, @Min(0) @Max(9) int fingerId) {
}
