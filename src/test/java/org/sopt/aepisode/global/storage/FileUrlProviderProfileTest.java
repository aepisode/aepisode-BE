package org.sopt.aepisode.global.storage;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.global.config.S3Config;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class FileUrlProviderProfileTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(S3Config.class, S3FileUrlProvider.class, DisabledFileUrlProvider.class);

    @Test
    void 개발_서버_환경이면_S3_주소_발급기를_사용한다() {
        contextRunner
                .withPropertyValues(
                        "spring.profiles.active=dev",
                        "app.s3.bucket=test-bucket",
                        "app.s3.region=ap-southeast-2")
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .getBean(FileUrlProvider.class).isInstanceOf(S3FileUrlProvider.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"local", "test", "prod"})
    void S3_설정이_없는_환경이면_주소_없이_실행된다(String profile) {
        contextRunner
                .withPropertyValues("spring.profiles.active=" + profile)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(FileUrlProvider.class);
                    assertThat(context.getBean(FileUrlProvider.class).getUrl("uploads/test/cover.webp")).isNull();
                });
    }
}
