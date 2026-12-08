package com.zeezaglobal.gymmanagement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** A biometric terminal (eSSL / ZKTeco) that pushes attendance over ADMS, linked to one gym by serial number. */
@Entity
@Table(name = "attendance_devices")
@Getter
@Setter
@NoArgsConstructor
public class AttendanceDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gym_id", nullable = false)
    private Gym gym;

    @Column(nullable = false, unique = true, length = 64)
    private String serialNumber;

    private String name;

    /** Scans made before this moment are ignored: the device's old history may use unrelated user IDs. */
    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime lastSeenAt;

    /** The device's own upload cursor, echoed back at handshake so it doesn't resend everything. */
    private String attLogStamp;

    /** OFF, TEST (only testMemberId) or ALL. Null on older rows means OFF. */
    @Column(length = 8)
    private String blockingMode;

    private Long testMemberId;

    /** Screen greetings: OFF, TEST (only greetingTestMemberId) or ALL. Null means OFF. */
    @Column(length = 8)
    private String greetingMode;

    private Long greetingTestMemberId;
}
