package org.sopt.aepisode.consent.domain;

public enum GuardianNoticeStatus {
    PENDING,
    SENT,
    FAILED,
    // 접수됐는지 끝내 확인하지 못하고 닫은 발송. 실제로는 도착했을 수 있어 FAILED와 구분한다.
    UNCONFIRMED
}
