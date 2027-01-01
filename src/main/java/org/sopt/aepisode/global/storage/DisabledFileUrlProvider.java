package org.sopt.aepisode.global.storage;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

// S3 설정이 dev 프로필에만 있어, 다른 환경에서도 앱이 실행되도록 주소 없이 응답한다.
// TODO: 운영 S3 구성이 정해지면 운영에서도 S3FileUrlProvider를 쓰도록 프로필을 바꾼다.
@Component
@Profile("!dev")
public class DisabledFileUrlProvider implements FileUrlProvider {

    @Override
    public String getUrl(String objectKey) {
        return null;
    }
}
