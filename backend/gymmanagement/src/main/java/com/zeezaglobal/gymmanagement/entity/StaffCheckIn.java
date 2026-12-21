package com.zeezaglobal.gymmanagement.entity;

import com.zeezaglobal.gymmanagement.dto.StaffKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** One visit by the owner, a manager or a trainer, taken from their scans on the door terminal. */
@Entity
@Table(name = "staff_check_ins", indexes = {
        @Index(name = "idx_staff_check_ins_gym_time", columnList = "gym_id, check_in_time")})
@Getter
@Setter
@NoArgsConstructor
public class StaffCheckIn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "gym_id", nullable = false)
    private Long gymId;

    /** The owner is a MANAGER record too. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StaffKind kind;

    @Column(name = "staff_id", nullable = false)
    private Long staffId;

    @Column(name = "check_in_time", nullable = false)
    private LocalDateTime checkInTime;

    @Column(name = "check_out_time")
    private LocalDateTime checkOutTime;
}
