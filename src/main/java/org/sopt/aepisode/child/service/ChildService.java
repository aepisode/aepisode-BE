package org.sopt.aepisode.child.service;

import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.child.domain.Child;
import org.sopt.aepisode.child.dto.request.CreateChildRequest;
import org.sopt.aepisode.child.dto.response.CreateChildResponse;
import org.sopt.aepisode.child.exception.ChildErrorCode;
import org.sopt.aepisode.child.repository.ChildRepository;
import org.sopt.aepisode.consent.service.ConsentService;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;

@Service
@RequiredArgsConstructor
public class ChildService {

    private final ChildRepository childRepository;

    private final GuardianService guardianService;
    private final ConsentService consentService;

    @Transactional
    public CreateChildResponse createChild(Long guardianId, CreateChildRequest request) {
        // 동시에 온 요청이 모두 아이가 없다고 판단하지 않도록 보호자 행을 먼저 잠근다.
        // 확인한 뒤에 잠그면 나중 요청이 DB 제약에 걸려 409가 아닌 500으로 끝난다.
        if (!guardianService.lockActiveGuardian(guardianId)) {
            throw new BusinessException(AuthErrorCode.INVALID_LOGIN);
        }
        if (childRepository.existsByGuardianId(guardianId)) {
            throw new BusinessException(ChildErrorCode.CHILD_ALREADY_REGISTERED);
        }
        if (!consentService.hasCompletedGuardianConsent(guardianId)) {
            throw new BusinessException(ChildErrorCode.GUARDIAN_CONSENT_NOT_COMPLETED);
        }

        Child child = childRepository.save(new Child(
                guardianId, request.name(), request.birthYear(), request.birthMonth(), request.gender()));
        return CreateChildResponse.from(child);
    }

    @Transactional(readOnly = true)
    public ChildProfile getProfile(Long guardianId) {
        return childRepository.findByGuardianId(guardianId)
                .map(child -> new ChildProfile(
                        child.getNickname(),
                        YearMonth.of(child.getBirthYear(), child.getBirthMonth()),
                        child.getGender()
                ))
                .orElseThrow(() -> new BusinessException(ChildErrorCode.CHILD_NOT_FOUND));
    }
}
