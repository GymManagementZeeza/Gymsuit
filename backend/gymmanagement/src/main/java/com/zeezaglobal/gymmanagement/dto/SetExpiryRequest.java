package com.zeezaglobal.gymmanagement.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** The date a member's membership should end, set by hand by gym staff. */
public record SetExpiryRequest(
        @NotNull LocalDate expiryDate
) {
}
