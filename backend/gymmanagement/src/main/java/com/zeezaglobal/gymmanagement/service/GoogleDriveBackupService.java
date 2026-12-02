package com.zeezaglobal.gymmanagement.service;

import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.InputStreamContent;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.drive.Drive;
import com.google.api.services.drive.DriveScopes;
import com.google.api.services.drive.model.File;
import com.google.api.services.drive.model.FileList;
import com.google.auth.http.HttpCredentialsAdapter;
import com.google.auth.oauth2.GoogleCredentials;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Uploads nightly database backups to Google Drive using a service account.
 *
 * <p>Setup (done once, on the server — see the backup properties in
 * {@code application.properties}):
 * <ol>
 *   <li>Create a service account in Google Cloud, enable the Drive API, and download its JSON key.</li>
 *   <li>Create a Drive folder for backups and share it with the service account's email (Editor).</li>
 *   <li>Set {@code BACKUP_DRIVE_CREDENTIALS} to the JSON key's path and {@code BACKUP_DRIVE_FOLDER_ID}
 *       to the folder's id (the part after {@code /folders/} in its Drive URL), then restart the backend.</li>
 * </ol>
 *
 * <p>Only {@link DriveScopes#DRIVE_FILE} is requested: the service account can create files and
 * manage the ones it created, nothing else. Until both properties are set the service reports
 * {@link #isConfigured()} as false and the nightly job simply skips the Drive copy (the local
 * copy is still saved).
 */
@Service
@Slf4j
public class GoogleDriveBackupService {

    private final String credentialsPath;
    private final String folderId;

    public GoogleDriveBackupService(
            @Value("${app.backup.drive-credentials:}") String credentialsPath,
            @Value("${app.backup.drive-folder-id:}") String folderId) {
        this.credentialsPath = credentialsPath == null ? "" : credentialsPath.trim();
        this.folderId = folderId == null ? "" : folderId.trim();
    }

    public boolean isConfigured() {
        return !credentialsPath.isBlank() && !folderId.isBlank();
    }

    /**
     * Uploads the backup ZIP into the configured Drive folder.
     *
     * @return the Drive file id of the uploaded backup
     */
    public String upload(String fileName, byte[] zipBytes) throws Exception {
        Drive drive = buildDrive();
        File metadata = new File();
        metadata.setName(fileName);
        metadata.setParents(List.of(folderId));
        InputStreamContent content =
                new InputStreamContent("application/zip", new ByteArrayInputStream(zipBytes));
        File uploaded = drive.files().create(metadata, content).setFields("id").execute();
        log.info("Backup uploaded to Google Drive: {} (file id {})", fileName, uploaded.getId());
        return uploaded.getId();
    }

    /**
     * Deletes backup files in the Drive folder older than {@code retentionDays}.
     *
     * @return how many files were deleted
     */
    public int deleteOlderThan(int retentionDays) throws Exception {
        Drive drive = buildDrive();
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        FileList list = drive.files().list()
                .setQ("'" + folderId + "' in parents and name contains 'gymsuit-backup-' and trashed = false")
                .setFields("files(id,name,createdTime)")
                .setPageSize(100)
                .execute();
        if (list.getFiles() == null) {
            return 0;
        }
        int deleted = 0;
        for (File file : list.getFiles()) {
            Instant created = file.getCreatedTime() == null
                    ? null
                    : Instant.ofEpochMilli(file.getCreatedTime().getValue());
            if (created != null && created.isBefore(cutoff)) {
                drive.files().delete(file.getId()).execute();
                log.info("Deleted old Drive backup: {}", file.getName());
                deleted++;
            }
        }
        return deleted;
    }

    private Drive buildDrive() throws Exception {
        GoogleCredentials credentials;
        try (FileInputStream in = new FileInputStream(credentialsPath)) {
            credentials = GoogleCredentials.fromStream(in)
                    .createScoped(List.of(DriveScopes.DRIVE_FILE));
        }
        return new Drive.Builder(
                GoogleNetHttpTransport.newTrustedTransport(),
                GsonFactory.getDefaultInstance(),
                new HttpCredentialsAdapter(credentials))
                .setApplicationName("GymSuit")
                .build();
    }
}
