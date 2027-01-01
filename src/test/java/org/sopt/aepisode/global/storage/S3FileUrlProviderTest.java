package org.sopt.aepisode.global.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class S3FileUrlProviderTest {

    private static final String BUCKET = "test-bucket";
    private static final String OBJECT_KEY = "uploads/stories/42/cover.webp";

    private S3Presigner s3Presigner;
    private S3FileUrlProvider provider;

    @BeforeEach
    void setUp() {
        // 서명은 네트워크 없이 계산되므로 가짜 인증 정보로 실제 주소를 만들어 확인한다.
        s3Presigner = S3Presigner.builder()
                .region(Region.AP_SOUTHEAST_2)
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("test-access-key", "test-secret-key")))
                .build();
        provider = new S3FileUrlProvider(s3Presigner, BUCKET);
    }

    @AfterEach
    void tearDown() {
        s3Presigner.close();
    }

    @Test
    void 객체_키로_요청하면_해당_버킷과_파일의_HTTPS_주소를_반환한다() {
        URI url = URI.create(provider.getUrl(OBJECT_KEY));

        assertThat(url.getScheme()).isEqualTo("https");
        assertThat(url.getHost()).isEqualTo("test-bucket.s3.ap-southeast-2.amazonaws.com");
        assertThat(url.getPath()).isEqualTo("/" + OBJECT_KEY);
    }

    @Test
    void 주소를_만들면_1시간_뒤_만료되는_서명이_포함된다() {
        URI url = URI.create(provider.getUrl(OBJECT_KEY));

        assertThat(url.getQuery().split("&"))
                .contains("X-Amz-Expires=3600")
                .anyMatch(parameter -> parameter.matches("X-Amz-Signature=[0-9a-f]{64}"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void 객체_키가_비어_있으면_주소를_만들_수_없다(String objectKey) {
        assertThatThrownBy(() -> provider.getUrl(objectKey))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 버킷_이름이_비어_있으면_생성할_수_없다() {
        assertThatThrownBy(() -> new S3FileUrlProvider(s3Presigner, " "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
