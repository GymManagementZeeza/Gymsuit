package com.zeezaglobal.gymmanagement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** One scan received from a device. Unique per (device, user, time), so resent logs are applied once. */
@Entity
@Table(name = "device_punches",
        uniqueConstraints = @UniqueConstraint(columnNames = {"device_id", "pin", "punch_time"}))
@Getter
@Setter
@NoArgsConstructor
public class DevicePunch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    /** The User ID typed on the device. Gyms enrol members using their GymSuit member ID. */
    @Column(name = "pin", nullable = false, length = 32)
    private String pin;

    @Column(name = "punch_time", nullable = false)
    private LocalDateTime punchTime;

    /** Null when the PIN matched no member of the device's gym. */
    private Long memberId;

    /** Set when the member had no paid-up plan on the day of this scan: EXPIRED or NO_PLAN. */
    @Column(length = 16)
    private String membershipIssue;

    /** For EXPIRED, the day the plan ran out. */
    private LocalDate planEndedOn;
}
