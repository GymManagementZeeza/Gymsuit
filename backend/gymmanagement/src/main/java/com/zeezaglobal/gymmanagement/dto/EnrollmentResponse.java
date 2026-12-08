package com.zeezaglobal.gymmanagement.dto;

/** state: WAITING (device hasn't collected it), ON_DEVICE, DONE or FAILED. */
public record EnrollmentResponse(Long id, String state, Integer returnCode) {
}
