package com.zeezaglobal.gymmanagement.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record SubscribeWithExpiryRequest(
        @NotNull Long planId,
        @NotNull LocalDate expiryDate
) {
}
