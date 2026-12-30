package org.sopt.aepisode.global.ai.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.global.ai.exception.AiDisabledException;
import org.sopt.aepisode.global.ai.service.AiSwitch;

import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AiClientTest {

    @Mock
    private AiSwitch aiSwitch;

    @Mock
    private Supplier<String> action;

    @InjectMocks
    private AiClient aiClient;

    @Test
    void AI가_활성화되어_있으면_외부_API_호출_결과를_반환한다() {
        // given
        given(action.get()).willReturn("동화 생성 결과");

        // when
        String result = aiClient.call(action);

        // then
        assertThat(result).isEqualTo("동화 생성 결과");
        verify(aiSwitch).checkEnabled();
        verify(action).get();
    }

    @Test
    void AI가_비활성화되어_있으면_외부_API를_호출하지_않는다() {
        // given
        willThrow(new AiDisabledException())
                .given(aiSwitch).checkEnabled();

        // when & then
        assertThatThrownBy(() -> aiClient.call(action))
                .isInstanceOf(AiDisabledException.class);

        verifyNoInteractions(action);
    }

    @Test
    void 외부_API를_호출하기_전에_AI_활성화_여부를_검증한다() {
        // when
        aiClient.call(action);

        // then
        InOrder inOrder = inOrder(aiSwitch, action);
        inOrder.verify(aiSwitch).checkEnabled();
        inOrder.verify(action).get();
    }

    @Test
    void 외부_API_호출에_실패하면_예외가_그대로_전파된다() {
        // given
        RuntimeException exception = new RuntimeException("외부 API 호출 실패");
        given(action.get()).willThrow(exception);

        // when & then
        assertThatThrownBy(() -> aiClient.call(action))
                .isSameAs(exception);

        verify(action, times(1)).get();
    }

    @Test
    void 외부_API를_호출할_때마다_AI_활성화_여부를_검증한다() {
        // when
        aiClient.call(action);
        aiClient.call(action);

        // then
        verify(aiSwitch, times(2)).checkEnabled();
        verify(action, times(2)).get();
    }
}
