package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    Optional<User> findByMemberId(Long memberId);

    Optional<User> findByTrainerId(Long trainerId);

    boolean existsByRole(Role role);

    long countByRole(Role role);

    List<User> findAllByRole(Role role);

    List<User> findAllByGymId(Long gymId);

    List<User> findAllByManagerId(Long managerId);

    List<User> findAllByEmailIn(Collection<String> emails);

    /** Members of [gymId] whose login the super admin disabled: hidden from the gym and kept out at the door. */
    @Query("select u.member.id from User u where u.enabled = false and u.member is not null and u.member.gym.id = :gymId")
    List<Long> findDisabledMemberIdsByGymId(@Param("gymId") Long gymId);
}
