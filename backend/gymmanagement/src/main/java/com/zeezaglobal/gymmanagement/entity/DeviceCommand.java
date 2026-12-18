package com.zeezaglobal.gymmanagement.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** An instruction waiting for a device to collect it. Fingerprint data is added only when it is sent. */
@Entity
@Table(name = "device_commands")
@Getter
@Setter
@NoArgsConstructor
public class DeviceCommand {

    public enum Type {
        QUERY_USER, QUERY_FINGERS, DELETE_USER, RESTORE_USER, RESTORE_FINGER, ENROLL_USER, ENROLL_FINGER,
        GREET_QUERY, GREET_SET, DELETE_FINGERS,
        /** Asks which fingers a member has, to show staff. Only finger numbers are kept from the answer. */
        FINGER_CHECK,
        /** A command written by hand into the database for trying out device features; sent as [text]. */
        RAW;

        /** Started by a person standing at the device, so never replayed later. */
        public boolean isEnrollment() {
            return this == ENROLL_USER || this == ENROLL_FINGER || this == DELETE_FINGERS;
        }

        /** Renaming a user to change the greeting on the device screen. */
        public boolean isGreeting() {
            return this == GREET_QUERY || this == GREET_SET;
        }

        public boolean isDoor() {
            return !isEnrollment() && !isGreeting() && this != FINGER_CHECK && this != RAW;
        }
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
    private Type type;

    private Integer fingerId;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime sentAt;

    private LocalDateTime doneAt;

    /** The device's result; negative means it failed. */
    private Integer returnCode;

    /** For RAW: the command line sent to the device. */
    @Column(columnDefinition = "TEXT")
    private String text;

    /** For RAW: everything the device posted back with its result. */
    @Column(columnDefinition = "TEXT")
    private String resultText;
}
