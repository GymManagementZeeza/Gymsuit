package com.zeezaglobal.gymmanagement.controller;

import com.zeezaglobal.gymmanagement.dto.BulkImportResult;
import com.zeezaglobal.gymmanagement.service.MemberBulkImportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/gyms/{gymId}/members/bulk-import")
@RequiredArgsConstructor
public class MemberBulkImportController {

    private final MemberBulkImportService bulkImportService;

    /**
     * Adds many existing members at once from an Excel file — one row per member, each with
     * their own plan and expiry date. Rows that fail are skipped and reported, never blocking
     * the rest of the file.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@security.canManageStaff(#gymId)")
    public BulkImportResult importMembers(@PathVariable Long gymId, @RequestParam("file") MultipartFile file) {
        return bulkImportService.importMembers(gymId, file);
    }

    /** The blank import file: the documented columns plus two example rows. */
    @GetMapping("/template")
    @PreAuthorize("@security.canManageStaff(#gymId)")
    public ResponseEntity<byte[]> template(@PathVariable Long gymId) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"gymsuit-member-import-template.xlsx\"")
                .body(bulkImportService.buildTemplate());
    }
}
