package com.zeezaglobal.gymmanagement.dto;

import java.util.List;

/** What one purge target actually removed, and what (if anything) refused to go. */
public record PurgeResult(
        String email,
        List<String> deleted,
        List<String> failed
) {
}
