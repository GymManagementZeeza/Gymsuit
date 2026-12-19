package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.GymTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GymTransactionRepository extends JpaRepository<GymTransaction, Long> {

    List<GymTransaction> findAllByGymIdOrderByOccurredOnDescCreatedAtDesc(Long gymId);

    List<GymTransaction> findAllByMemberId(Long memberId);

    Optional<GymTransaction> findByIdAndGymId(Long id, Long gymId);
}
