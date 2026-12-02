package com.zeezaglobal.gymmanagement.dto;

import jakarta.validation.constraints.NotBlank;

/** Sets a gym's GymSuit plan — body of POST /api/gyms/{gymId}/plan. */
public record GymPlanRequest(@NotBlank String plan) {
}
