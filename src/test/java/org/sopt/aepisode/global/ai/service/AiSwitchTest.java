package org.sopt.aepisode.global.ai.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.global.ai.exception.AiDisabledException;
import org.sopt.aepisode.global.ai.repository.AppSettingRepository;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class AiSwitchTest {

    private static final String AI_KEY = "AI_GENERATION_ENABLED";

    @Mock
    private AppSettingRepository appSettingRepository;

    @InjectMocks
    private AiSwitch aiSwitch;

    @Test
    void AI가_활성화되어_있으면_예외가_발생하지_않는다() {
        // given
        given(appSettingRepository.findEnabled(AI_KEY))
                .willReturn(Optional.of(true));

        // when & then
        assertThatCode(aiSwitch::checkEnabled)
                .doesNotThrowAnyException();
    }

    @Test
    void AI가_비활성화되어_있으면_예외가_발생한다() {
        // given
        given(appSettingRepository.findEnabled(AI_KEY))
                .willReturn(Optional.of(false));

        // when & then
        assertThatThrownBy(aiSwitch::checkEnabled)
                .isInstanceOf(AiDisabledException.class);
    }

    @Test
    void AI_설정이_존재하지_않으면_예외가_발생한다() {
        // given
        given(appSettingRepository.findEnabled(AI_KEY))
                .willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(aiSwitch::checkEnabled)
                .isInstanceOf(AiDisabledException.class);
    }

    @Test
    void DB_조회에_실패하면_데이터_접근_예외가_전파된다() {
        // given
        given(appSettingRepository.findEnabled(AI_KEY))
                .willThrow(new DataAccessResourceFailureException("DB 연결 실패"));

        // when & then
        assertThatThrownBy(aiSwitch::checkEnabled)
                .isInstanceOf(DataAccessResourceFailureException.class);
    }

    @Test
    void AI가_비활성화되면_다음_검증부터_예외가_발생한다() {
        // given
        given(appSettingRepository.findEnabled(AI_KEY))
                .willReturn(Optional.of(true))
                .willReturn(Optional.of(false));

        // when & then
        assertThatCode(aiSwitch::checkEnabled)
                .doesNotThrowAnyException();

        assertThatThrownBy(aiSwitch::checkEnabled)
                .isInstanceOf(AiDisabledException.class);
    }
}
