package com.zeezaglobal.gymmanagement.dto;

import java.util.List;

/** Result of a member bulk import: how many rows were added, and why the rest were skipped. */
public record BulkImportResult(
        int totalRows,
        int imported,
        int failed,
        List<RowError> errors
) {
    public record RowError(
            int row,
            String email,
            String message
    ) {
    }
}
