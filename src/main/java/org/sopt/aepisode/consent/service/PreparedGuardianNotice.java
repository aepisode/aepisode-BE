package org.sopt.aepisode.consent.service;

// recovery가 true면 결과를 모르는 기존 발송을 다시 확인하는 요청이다.
public record PreparedGuardianNotice(Long noticeId, boolean recovery) {
}
