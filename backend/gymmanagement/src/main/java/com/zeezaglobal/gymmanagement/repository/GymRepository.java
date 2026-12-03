package com.zeezaglobal.gymmanagement.repository;

import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.GymPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GymRepository extends JpaRepository<Gym, Long> {

    List<Gym> findByNameContainingIgnoreCase(String name);

    java.util.Optional<Gym> findFirstByIndependentTrueOrderByIdAsc();

    long countByPlan(GymPlan plan);

    /** Gyms an owner (a Manager) owns, oldest first. */
    List<Gym> findAllByOwnerIdOrderByIdAsc(Long ownerId);

    @org.springframework.data.jpa.repository.Query("select g.id from Gym g where g.owner.id = :ownerId")
    java.util.Set<Long> findIdsByOwnerId(@org.springframework.data.repository.query.Param("ownerId") Long ownerId);

    boolean existsByEmailIgnoreCase(String email);
}
