package org.sopt.aepisode.global.storage;

public interface FileUrlProvider {

    // 비공개 파일을 일정 시간 동안 열 수 있는 주소를 만든다. 저장소를 쓰지 않는 환경에서는 null을 반환한다.
    String getUrl(String objectKey);
}
