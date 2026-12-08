package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {

    List<Member> findAllByGymId(Long gymId);

    long countByGymId(Long gymId);

    Optional<Member> findByIdAndGymId(Long id, Long gymId);

    Optional<Member> findByGymIdAndEmail(Long gymId, String email);

    List<Member> findAllByTrainerId(Long trainerId);

    /** Ids only: door blocking asks every few seconds and must not load whole member records. */
    @org.springframework.data.jpa.repository.Query("select m.id from Member m where m.gym.id = :gymId")
    List<Long> findIdsByGymId(@org.springframework.data.repository.query.Param("gymId") Long gymId);
}
