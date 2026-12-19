package com.zeezaglobal.gymmanagement.dto;

import java.time.Instant;

/**
 * The latest login code for one email, for the super admin to read out over the
 * phone when the email doesn't arrive. status is ACTIVE (usable now), USED or
 * EXPIRED. The person fields are null when the email has no account yet
 * (sign-up codes).
 */
public record AdminOtpResponse(
        String email,
        String code,
        String status,
        Instant expiresAt,
        Long userId,
        String role,
        String name,
        String phone,
        String gymName
) {
}
