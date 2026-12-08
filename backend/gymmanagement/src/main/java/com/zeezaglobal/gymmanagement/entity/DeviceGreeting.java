package com.zeezaglobal.gymmanagement.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** The name GymSuit has put on a device for a member, so the screen greets them on their next scan. */
@Entity
@Table(name = "device_greetings", uniqueConstraints = @UniqueConstraint(columnNames = {"device_id", "member_id"}))
@Getter
@Setter
@NoArgsConstructor
public class DeviceGreeting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    /** The name the device last confirmed. Null if it has never been changed. */
    private String shownName;

    /** The name being applied. */
    private String wantedName;

    private LocalDateTime askedAt;

    /** Encrypted user record, held only between reading it from the device and writing it back. */
    @Column(columnDefinition = "TEXT")
    private String userData;
}
