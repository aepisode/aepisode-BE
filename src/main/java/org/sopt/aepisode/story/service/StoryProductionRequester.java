package org.sopt.aepisode.story.service;

// Worker에 제작을 맡긴다. 추후 SQS로 구현할 예정이다.
// - 접수와 별 차감이 커밋된 뒤에 부른다.
// - 맡기지 못하면 예외를 던져야 한다. 그러면 제작을 실패로 바꾸고 별을 돌려준다.
// - 예외가 나도 메시지는 전달됐을 수 있고, 같은 메시지가 두 번 올 수도 있다.
//   Worker가 부를 제작 서비스는 제작이 아직 PROCESSING인지 확인하고 시작해야 한다.
// - 완성을 저장할 때도 보호자를 먼저 잠그고 PROCESSING인지 다시 확인해야 한다.
//   그러지 않으면 이미 별을 돌려준 제작이 완성으로 바뀔 수 있다.
public interface StoryProductionRequester {

    void request(Long productionId);
}
