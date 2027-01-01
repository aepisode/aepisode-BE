package org.sopt.aepisode.story.infrastructure;

import org.sopt.aepisode.story.service.StoryProductionRequester;
import org.springframework.stereotype.Component;

// TODO: 추후 SQS 구현으로 바꾸고 이 클래스는 지운다.
//  아직 제작할 Worker가 없어 항상 실패시킨다. 성공한 척하면 별만 쓰고 동화가 계속 제작 중으로 남는다.
@Component
public class UnavailableStoryProductionRequester implements StoryProductionRequester {

    @Override
    public void request(Long productionId) {
        throw new UnsupportedOperationException("동화를 제작할 Worker가 아직 없습니다.");
    }
}
