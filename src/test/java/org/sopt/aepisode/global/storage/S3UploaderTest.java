package org.sopt.aepisode.global.storage;

import java.io.IOException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class S3UploaderTest {

    private static final String BUCKET = "test-bucket";
    private static final String PATH = "stories/42/cover.png";
    private static final String CONTENT_TYPE = "image/png";

    @Mock
    private S3Client s3Client;

    private S3Uploader uploader;

    @BeforeEach
    void setUp() {
        uploader = new S3Uploader(s3Client, BUCKET);
    }

    @Test
    void 파일을_업로드하면_지정한_버킷에_내용을_보내고_객체_키를_반환한다() throws IOException {
        byte[] content = {1, 2, 3};
        String expectedKey = "uploads/stories/42/cover.png";

        String result = uploader.upload(PATH, content, CONTENT_TYPE);

        var requestCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
        var bodyCaptor = ArgumentCaptor.forClass(RequestBody.class);
        verify(s3Client).putObject(requestCaptor.capture(), bodyCaptor.capture());

        PutObjectRequest request = requestCaptor.getValue();
        assertThat(request.bucket()).isEqualTo(BUCKET);
        assertThat(request.key()).isEqualTo(expectedKey);
        assertThat(request.contentType()).isEqualTo(CONTENT_TYPE);
        assertThat(result).isEqualTo(expectedKey);

        try (var stream = bodyCaptor.getValue().contentStreamProvider().newStream()) {
            assertThat(stream.readAllBytes()).containsExactly(content);
        }
    }

    @Test
    void 파일_내용이_비어_있으면_S3를_호출하지_않는다() {
        assertThatThrownBy(() -> uploader.upload(PATH, new byte[0], CONTENT_TYPE))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(s3Client);
    }

    @Test
    void S3_업로드가_실패하면_예외를_호출자에게_전달한다() {
        var failure = S3Exception.builder().statusCode(503).message("Unavailable").build();
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(failure);

        assertThatThrownBy(() -> uploader.upload(PATH, new byte[]{1}, CONTENT_TYPE))
                .isSameAs(failure);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/stories/a.png", "uploads/a.png", "stories/../a.png"})
    void 잘못된_경로를_전달하면_예외가_발생하고_S3를_호출하지_않는다(String invalidPath) {
        assertThatThrownBy(() -> uploader.upload(invalidPath, new byte[]{1}, CONTENT_TYPE))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(s3Client);
    }
}
