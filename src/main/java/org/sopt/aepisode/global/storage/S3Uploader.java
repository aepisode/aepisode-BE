package org.sopt.aepisode.global.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.Arrays;

@Component
@Profile("dev")
public class S3Uploader {

    private final S3Client s3Client;
    private final String bucket;

    public S3Uploader(S3Client s3Client, @Value("${app.s3.bucket}") String bucket) {
        Assert.hasText(bucket, "S3 버킷 이름이 필요합니다.");
        this.s3Client = s3Client;
        this.bucket = bucket;
    }

    public String upload(String relativePath, byte[] content, String contentType) {
        Assert.hasText(relativePath, "업로드할 파일 경로가 필요합니다.");
        Assert.isTrue(!relativePath.startsWith("/"), "업로드 경로는 상대 경로여야 합니다.");
        Assert.isTrue(!relativePath.startsWith("uploads/"), "업로드 경로에 uploads/ 접두사를 포함할 수 없습니다.");
        Assert.isTrue(!Arrays.asList(relativePath.split("/")).contains(".."),
                "업로드 경로에 상위 경로(..)를 포함할 수 없습니다.");

        Assert.isTrue(content != null && content.length > 0, "업로드할 파일이 비어 있습니다.");
        Assert.hasText(contentType, "콘텐츠 타입이 필요합니다.");

        String objectKey = "uploads/" + relativePath;
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .contentType(contentType)
                .build();

        s3Client.putObject(request, RequestBody.fromBytes(content));
        return objectKey;
    }
}
