package org.sopt.aepisode.child.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.child.domain.Child;
import org.sopt.aepisode.child.domain.Gender;
import org.sopt.aepisode.child.dto.request.CreateChildRequest;
import org.sopt.aepisode.child.dto.response.CreateChildResponse;
import org.sopt.aepisode.child.exception.ChildErrorCode;
import org.sopt.aepisode.child.repository.ChildRepository;
import org.sopt.aepisode.consent.service.ConsentService;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.ErrorCode;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ChildServiceTest {

    private static final Long GUARDIAN_ID = 1L;
    private static final Long CHILD_ID = 10L;
    private static final CreateChildRequest REQUEST = new CreateChildRequest("하준", 2021, 5, Gender.MALE);

    @Mock
    private ChildRepository childRepository;

    @Mock
    private GuardianService guardianService;

    @Mock
    private ConsentService consentService;

    @InjectMocks
    private ChildService childService;

    @Test
    void 보호자_동의를_마쳤으면_보호자를_잠근_뒤_아이를_등록하고_가입을_완료한다() {
        when(guardianService.lockActiveGuardian(GUARDIAN_ID)).thenReturn(true);
        when(consentService.hasCompletedGuardianConsent(GUARDIAN_ID)).thenReturn(true);
        when(childRepository.save(any(Child.class))).thenAnswer(invocation -> {
            Child child = invocation.getArgument(0);
            assertThat(child.getGuardianId()).isEqualTo(GUARDIAN_ID);
            ReflectionTestUtils.setField(child, "id", CHILD_ID);
            return child;
        });

        CreateChildResponse response = childService.createChild(GUARDIAN_ID, REQUEST);

        assertThat(response).isEqualTo(new CreateChildResponse(CHILD_ID, "하준", 2021, 5, Gender.MALE, "DONE"));
        InOrder order = inOrder(guardianService, childRepository);
        order.verify(guardianService).lockActiveGuardian(GUARDIAN_ID);
        order.verify(childRepository).existsByGuardianId(GUARDIAN_ID);
        order.verify(childRepository).save(any(Child.class));
    }

    @Test
    void 활성_상태가_아닌_보호자는_아이를_등록할_수_없다() {
        when(guardianService.lockActiveGuardian(GUARDIAN_ID)).thenReturn(false);

        assertRejected(AuthErrorCode.INVALID_LOGIN);
        verifyNoInteractions(childRepository, consentService);
    }

    @Test
    void 이미_아이를_등록했으면_다시_등록할_수_없다() {
        when(guardianService.lockActiveGuardian(GUARDIAN_ID)).thenReturn(true);
        when(childRepository.existsByGuardianId(GUARDIAN_ID)).thenReturn(true);

        assertRejected(ChildErrorCode.CHILD_ALREADY_REGISTERED);
        verify(childRepository, never()).save(any());
    }

    @Test
    void 보호자_동의를_마치지_않았으면_아이를_등록할_수_없다() {
        when(guardianService.lockActiveGuardian(GUARDIAN_ID)).thenReturn(true);
        when(consentService.hasCompletedGuardianConsent(GUARDIAN_ID)).thenReturn(false);

        assertRejected(ChildErrorCode.GUARDIAN_CONSENT_NOT_COMPLETED);
        verify(childRepository, never()).save(any());
    }

    private void assertRejected(ErrorCode errorCode) {
        assertThatThrownBy(() -> childService.createChild(GUARDIAN_ID, REQUEST))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(errorCode));
    }
}
