package org.sopt.aepisode.global.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.time.Duration;

@Component
@Profile("dev")
public class S3FileUrlProvider implements FileUrlProvider {

    private static final Duration URL_EXPIRATION = Duration.ofHours(1);

    private final S3Presigner s3Presigner;
    private final String bucket;

    public S3FileUrlProvider(S3Presigner s3Presigner, @Value("${app.s3.bucket}") String bucket) {
        Assert.hasText(bucket, "S3 버킷 이름이 필요합니다.");
        this.s3Presigner = s3Presigner;
        this.bucket = bucket;
    }

    // 버킷을 공개하지 않고 파일을 보여주기 위해 만료 시간이 있는 서명 주소를 쓴다.
    // 서명은 서버 안에서 계산하므로 파일이 실제로 있는지는 확인하지 않는다.
    @Override
    public String getUrl(String objectKey) {
        Assert.hasText(objectKey, "주소를 만들 파일의 객체 키가 필요합니다.");

        return s3Presigner.presignGetObject(presign -> presign
                        .signatureDuration(URL_EXPIRATION)
                        .getObjectRequest(request -> request.bucket(bucket).key(objectKey)))
                .url()
                .toString();
    }
}
