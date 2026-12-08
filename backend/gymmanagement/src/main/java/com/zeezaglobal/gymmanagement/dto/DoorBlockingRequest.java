package com.zeezaglobal.gymmanagement.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record DoorBlockingRequest(@NotNull @Pattern(regexp = "OFF|TEST|ALL") String mode, Long testMemberId) {
}
