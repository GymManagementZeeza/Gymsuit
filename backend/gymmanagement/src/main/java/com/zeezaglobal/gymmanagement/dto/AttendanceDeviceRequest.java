package com.zeezaglobal.gymmanagement.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AttendanceDeviceRequest(
        @NotBlank
        @Pattern(regexp = "[A-Za-z0-9_-]{1,64}", message = "Serial number may only contain letters, numbers, - and _")
        String serialNumber,
        @Size(max = 100) String name
) {
}
