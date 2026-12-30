package org.sopt.aepisode.auth.repository;

import java.util.List;
import java.util.Optional;
import org.sopt.aepisode.auth.domain.SocialCredential;
import org.sopt.aepisode.auth.domain.SocialProvider;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SocialCredentialRepository extends JpaRepository<SocialCredential, Long> {

	Optional<SocialCredential> findByGuardianIdAndProvider(Long guardianId, SocialProvider provider);

	List<SocialCredential> findAllByGuardianId(Long guardianId);
}
