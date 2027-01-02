package org.sopt.aepisode.story.service;

// created가 false면 같은 요청이 먼저 접수한 제작이다. 이때는 Worker에 다시 맡기지 않는다.
record AcceptedProduction(Long productionId, Long storyId, boolean created) {
}
