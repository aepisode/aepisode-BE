package org.sopt.aepisode.child.repository;

import org.sopt.aepisode.child.domain.Child;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ChildRepository extends JpaRepository<Child, Long> {

    Optional<Child> findByGuardianId(Long guardianId);

    boolean existsByGuardianId(Long guardianId);
}
