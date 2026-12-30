package org.sopt.aepisode.global.ai.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AppSettingRepositoryTest {

    private static final String AI_KEY = "AI_GENERATION_ENABLED";

    @Autowired
    private AppSettingRepository appSettingRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void AI가_활성화되어_있으면_true를_반환한다() {
        // given
        updateEnabled(true);

        // when
        Optional<Boolean> result = appSettingRepository.findEnabled(AI_KEY);

        // then
        assertThat(result).contains(true);
    }

    @Test
    void AI가_비활성화되어_있으면_false를_반환한다() {
        // given
        updateEnabled(false);

        // when
        Optional<Boolean> result = appSettingRepository.findEnabled(AI_KEY);

        // then
        assertThat(result).contains(false);
    }

    @Test
    void 존재하지_않는_설정_키를_조회하면_빈_Optional을_반환한다() {
        // when
        Optional<Boolean> result = appSettingRepository.findEnabled("UNKNOWN_KEY");

        // then
        assertThat(result).isEmpty();
    }

    @Test
    void AI_설정값이_변경되면_다음_조회에_반영된다() {
        // given
        updateEnabled(true);
        assertThat(appSettingRepository.findEnabled(AI_KEY)).contains(true);

        // when
        updateEnabled(false);

        // then
        assertThat(appSettingRepository.findEnabled(AI_KEY)).contains(false);
    }

    @Test
    void AI를_다시_활성화하면_다음_조회에_반영된다() {
        // given
        updateEnabled(false);
        assertThat(appSettingRepository.findEnabled(AI_KEY)).contains(false);

        // when
        updateEnabled(true);

        // then
        assertThat(appSettingRepository.findEnabled(AI_KEY)).contains(true);
    }

    private void updateEnabled(boolean enabled) {
        jdbcTemplate.update(
                "UPDATE app_setting SET enabled = ?, updated_at = NOW() WHERE setting_key = ?",
                enabled, AI_KEY
        );
    }
}
