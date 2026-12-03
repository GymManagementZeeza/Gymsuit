package com.zeezaglobal.gymmanagement.dto;

import java.util.List;

/** What one gym delete actually removed, and what (if anything) refused to go. */
public record GymDeleteResult(
        Long gymId,
        String gymName,
        List<String> deleted,
        List<String> failed
) {
}
