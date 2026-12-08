package com.zeezaglobal.gymmanagement.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** An encrypted fingerprint template, held only while its member is blocked from a device. */
@Entity
@Table(name = "device_fingerprints",
        uniqueConstraints = @UniqueConstraint(columnNames = {"device_id", "member_id", "finger_id"}))
@Getter
@Setter
@NoArgsConstructor
public class DeviceFingerprint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "finger_id", nullable = false)
    private int fingerId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String data;

    @Column(nullable = false)
    private LocalDateTime backedUpAt;
}
