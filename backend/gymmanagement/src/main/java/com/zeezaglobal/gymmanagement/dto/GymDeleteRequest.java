package com.zeezaglobal.gymmanagement.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Deletes a gym permanently. Needs a fresh OTP from the super admin — request a
 * code with POST /api/mobile/auth/send-otp (the super admin's own email) and send
 * it here. The code is valid 5 minutes and single-use — one OTP, one delete.
 */
public record GymDeleteRequest(
        @NotBlank @Pattern(regexp = "\\d{6}", message = "OTP must be 6 digits") String otp
) {
}
