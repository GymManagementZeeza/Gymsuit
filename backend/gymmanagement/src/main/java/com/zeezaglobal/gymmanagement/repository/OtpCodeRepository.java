package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.OtpCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OtpCodeRepository extends JpaRepository<OtpCode, Long> {

    Optional<OtpCode> findTopByEmailAndConsumedFalseOrderByIdDesc(String email);

    /** Codes expiring after [after], newest first — the super admin's recent-codes view. */
    List<OtpCode> findAllByExpiresAtAfterOrderByIdDesc(Instant after);

    void deleteAllByEmail(String email);
}
