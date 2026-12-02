package com.zeezaglobal.gymmanagement.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Nightly full-database backup. Runs every night at 02:00 IST by default and reuses the
 * manual export ({@link DatabaseExportService}): the whole database as a ZIP (one CSV per
 * table), saved as a local copy on the server disk and uploaded to Google Drive.
 *
 * <p>Copies older than {@code app.backup.retention-days} (default 30) are deleted, locally
 * and on Drive. If Drive is not configured yet (no service-account credentials / folder id),
 * the job logs a warning and keeps the local copy — the backup never fails just because
 * Drive is missing. A Drive upload failure likewise only logs an error; the local copy
 * is already safe.
 *
 * <p>Config (see {@code application.properties}, all overridable with env vars):
 * {@code BACKUP_CRON}, {@code BACKUP_ENABLED}, {@code BACKUP_LOCAL_DIR},
 * {@code BACKUP_RETENTION_DAYS}, {@code BACKUP_DRIVE_CREDENTIALS},
 * {@code BACKUP_DRIVE_FOLDER_ID}.
 *
 * <p>Run it on demand with {@code POST /api/admin/backup/run-now} (ADMIN/OWNER) — useful
 * to verify the Drive setup right after configuring it.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DatabaseBackupTask {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm");

    private final DatabaseExportService exportService;
    private final GoogleDriveBackupService driveBackupService;

    @Value("${app.backup.enabled:true}")
    private boolean enabled;

    @Value("${app.backup.local-dir:backups}")
    private String localDir;

    @Value("${app.backup.retention-days:30}")
    private int retentionDays;

    @Scheduled(cron = "${app.backup.cron:0 0 2 * * *}", zone = "Asia/Kolkata")
    public String run() {
        if (!enabled) {
            log.info("Database backup task skipped (app.backup.enabled=false)");
            return "skipped (disabled)";
        }
        int retention = Math.max(1, retentionDays);
        String fileName = "gymsuit-backup-" + ZonedDateTime.now(IST).format(FILE_STAMP) + ".zip";
        try {
            byte[] zip = exportService.exportDatabaseZip();
            Path localFile = saveLocally(fileName, zip);

            String driveResult;
            if (driveBackupService.isConfigured()) {
                try {
                    String fileId = driveBackupService.upload(fileName, zip);
                    driveResult = "Drive: uploaded (" + fileId + ")";
                } catch (Exception e) {
                    log.error("Database backup: Google Drive upload failed for {} — local copy kept at {}",
                            fileName, localFile, e);
                    driveResult = "Drive: FAILED (" + e.getMessage() + ")";
                }
            } else {
                log.warn("Database backup: Google Drive not configured "
                        + "(set BACKUP_DRIVE_CREDENTIALS and BACKUP_DRIVE_FOLDER_ID) — local copy only");
                driveResult = "Drive: skipped (not configured)";
            }

            int prunedLocal = pruneLocal(retention);
            int prunedDrive = 0;
            if (driveBackupService.isConfigured()) {
                try {
                    prunedDrive = driveBackupService.deleteOlderThan(retention);
                } catch (Exception e) {
                    log.error("Database backup: pruning old Drive backups failed", e);
                }
            }

            String summary = "Backup " + fileName + " (" + zip.length + " bytes) saved to " + localFile
                    + "; " + driveResult
                    + "; pruned " + prunedLocal + " local, " + prunedDrive + " Drive.";
            log.info(summary);
            return summary;
        } catch (Exception e) {
            log.error("Database backup failed", e);
            return "Backup FAILED: " + e.getMessage();
        }
    }

    private Path saveLocally(String fileName, byte[] zip) throws IOException {
        Path dir = Path.of(localDir);
        Files.createDirectories(dir);
        Path file = dir.resolve(fileName);
        Files.write(file, zip);
        return file;
    }

    /** Deletes local backup files older than the retention window. Returns how many were deleted. */
    private int pruneLocal(int retention) {
        try {
            Path dir = Path.of(localDir);
            if (!Files.isDirectory(dir)) {
                return 0;
            }
            Instant cutoff = Instant.now().minus(retention, ChronoUnit.DAYS);
            int deleted = 0;
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "gymsuit-backup-*.zip")) {
                for (Path file : stream) {
                    if (Files.getLastModifiedTime(file).toInstant().isBefore(cutoff)) {
                        Files.deleteIfExists(file);
                        log.info("Deleted old local backup: {}", file);
                        deleted++;
                    }
                }
            }
            return deleted;
        } catch (Exception e) {
            log.error("Database backup: pruning old local backups failed", e);
            return 0;
        }
    }
}
