package com.zeezaglobal.gymmanagement.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A finger the device reported holding for a member. Only the finger number is kept, never the template,
 * so staff can see which fingers are already enrolled.
 */
@Entity
@Table(name = "device_enrolled_fingers",
        uniqueConstraints = @UniqueConstraint(columnNames = {"device_id", "member_id", "finger_id"}))
@Getter
@Setter
@NoArgsConstructor
public class EnrolledFinger {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "finger_id", nullable = false)
    private int fingerId;

    /** When the device last reported this finger. */
    @Column(nullable = false)
    private LocalDateTime seenAt;
}
