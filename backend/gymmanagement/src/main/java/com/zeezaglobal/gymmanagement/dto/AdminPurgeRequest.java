package com.zeezaglobal.gymmanagement.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Purges everything belonging to ONE account: their member/trainer/manager records
 * and all linked data (payments, subscriptions, food, workouts, health records,
 * challenges, points, refresh tokens, OTP codes). One account per call — no bulk
 * delete. Used to clean up after a login was deleted — the user row itself is
 * already gone, so the request carries the email the person records were created
 * with, plus the deleted login's user id when known (needed to clear the
 * user-keyed rows: health, workouts, food, tokens).
 *
 * Permanent deletion needs a fresh OTP: the super admin requests a code with
 * POST /api/mobile/auth/send-otp (their own email) and sends it here. The code
 * is valid 5 minutes and single-use — one OTP, one purge.
 */
public record AdminPurgeRequest(
        @NotBlank @Email String email,
        Long userId,
        @NotBlank @Pattern(regexp = "\\d{6}", message = "OTP must be 6 digits") String otp
) {
}
