package com.zeezaglobal.gymmanagement.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** A member GymSuit is blocking (or trying to block) on a device. No row means GymSuit leaves them alone. */
@Entity
@Table(name = "device_users", uniqueConstraints = @UniqueConstraint(columnNames = {"device_id", "member_id"}))
@Getter
@Setter
@NoArgsConstructor
public class DeviceUser {

    public enum State {
        /** Waiting for the device to send a copy of the user and fingerprints. */
        BACKING_UP,
        /** Removed from the device; the copy here is the only way back. */
        BLOCKED,
        RESTORING,
        /** Left on the device on purpose; see the note. */
        SKIPPED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "VARCHAR(16)")
    private State state;

    private String note;

    /** Encrypted user record as the device sent it. */
    @Column(columnDefinition = "TEXT")
    private String userData;

    private LocalDateTime backedUpAt;

    /** When the current step began; copies older than this are stale. */
    @Column(nullable = false)
    private LocalDateTime requestedAt;
}
