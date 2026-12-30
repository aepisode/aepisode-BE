package org.sopt.aepisode.global.ai.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.global.exception.GlobalExceptionHandler;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AiDisabledExceptionTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void AI_비활성화_예외가_발생하면_AI_DISABLED_에러_코드를_가진다() {
        // when
        AiDisabledException exception = new AiDisabledException();

        // then
        assertThat(exception.getErrorCode()).isEqualTo(AiErrorCode.AI_DISABLED);
    }

    @Test
    void AI_비활성화_예외가_발생하면_503_에러_응답을_반환한다() throws Exception {
        // when & then
        mockMvc.perform(get("/test/ai-disabled"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("AI_503_001"))
                .andExpect(jsonPath("$.error.message")
                        .value("지금은 동화를 만들 수 없습니다. 잠시 후 다시 시도해 주세요."))
                .andExpect(jsonPath("$.error.errorMessage").doesNotExist())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @RestController
    static class TestController {

        @GetMapping("/test/ai-disabled")
        public void throwAiDisabledException() {
            throw new AiDisabledException();
        }
    }
}
