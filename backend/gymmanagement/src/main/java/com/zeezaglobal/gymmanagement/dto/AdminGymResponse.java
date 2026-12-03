package com.zeezaglobal.gymmanagement.dto;

import com.zeezaglobal.gymmanagement.entity.Gym;

/** One gym as the super admin sees it: profile, plan, owner and headcounts. */
public record AdminGymResponse(
        Long id,
        String name,
        String plan,
        ManagerResponse owner,
        long memberCount,
        long trainerCount
) {
    public static AdminGymResponse fromEntity(Gym gym, long memberCount, long trainerCount) {
        return new AdminGymResponse(
                gym.getId(),
                gym.getName(),
                gym.effectivePlan().name(),
                gym.getOwner() != null ? ManagerResponse.fromEntity(gym.getOwner()) : null,
                memberCount,
                trainerCount
        );
    }
}
