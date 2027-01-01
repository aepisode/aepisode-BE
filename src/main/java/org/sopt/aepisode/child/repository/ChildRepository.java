package org.sopt.aepisode.child.repository;

import java.util.Optional;
import org.sopt.aepisode.child.domain.Child;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChildRepository extends JpaRepository<Child, Long> {

	Optional<Child> findByGuardianId(Long guardianId);
}
