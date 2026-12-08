package com.zeezaglobal.gymmanagement.dto;

import java.util.List;

/** What switching blocking on would affect, and where each affected member stands now. */
public record DoorStatusResponse(int totalMembers, int unpaidMembers, List<Entry> entries) {
    public record Entry(Long deviceId, Long memberId, String state, String note) {
    }
}
