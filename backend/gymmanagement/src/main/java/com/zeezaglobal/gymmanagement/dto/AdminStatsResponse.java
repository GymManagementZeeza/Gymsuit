package com.zeezaglobal.gymmanagement.dto;

import java.util.Map;

/** Platform-wide totals for the super admin dashboard. */
public record AdminStatsResponse(
        long totalGyms,
        long premiumGyms,
        long freeGyms,
        long gymOwners,
        long totalMembers,
        long totalTrainers,
        long totalUsers,
        Map<String, Long> usersByRole
) {
}
