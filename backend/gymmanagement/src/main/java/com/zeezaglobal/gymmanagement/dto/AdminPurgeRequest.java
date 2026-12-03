package com.zeezaglobal.gymmanagement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * Purges everything belonging to the given accounts: their member/trainer/manager
 * records and all linked data (payments, subscriptions, food, workouts, health records,
 * challenges, points, refresh tokens, OTP codes). Used to clean up after a login was
 * deleted — the user row itself is already gone, so each target carries the email the
 * person records were created with, plus the deleted login's user id when known
 * (needed to clear the user-keyed rows: health, workouts, food, tokens).
 */
public record AdminPurgeRequest(
        @NotEmpty List<@Valid PurgeTarget> targets
) {
    public record PurgeTarget(
            @NotBlank @Email String email,
            Long userId
    ) {
    }
}
