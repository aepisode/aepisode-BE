package org.sopt.aepisode.child.dto.response;

import org.sopt.aepisode.child.domain.Child;
import org.sopt.aepisode.child.domain.Gender;

public record CreateChildResponse(
        Long childId,
        String name,
        int birthYear,
        int birthMonth,
        Gender gender,
        String onboardingStep
) {

    // 아이 등록이 마지막 가입 단계라서 등록하면 항상 DONE이다.
    public static CreateChildResponse from(Child child) {
        return new CreateChildResponse(
                child.getId(),
                child.getNickname(),
                child.getBirthYear(),
                child.getBirthMonth(),
                child.getGender(),
                "DONE");
    }

    @Override
    public String toString() {
        return "CreateChildResponse[redacted]";
    }
}
