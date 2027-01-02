package org.sopt.aepisode.child.dto.request;

import jakarta.validation.constraints.*;
import org.hibernate.validator.constraints.CodePointLength;
import org.sopt.aepisode.child.domain.Gender;

import java.time.YearMonth;
import java.time.ZoneId;

public record CreateChildRequest(
        // DB와 같은 기준으로 세도록 @Size 대신 쓴다. @Size는 이모지 하나를 두 글자로 센다.
        @NotBlank(message = "아이 이름을 입력해 주세요.")
        @CodePointLength(max = 10, message = "아이 이름은 10자까지 입력할 수 있습니다.")
        @Pattern(regexp = "\\P{Cc}*", message = "아이 이름에 사용할 수 없는 문자가 있습니다.")
        String name,

        @NotNull(message = "출생연도를 입력해 주세요.")
        // 가입할 때 나이는 제한하지 않는다. 잘못 입력한 값만 막는다.
        @Min(value = 1900, message = "출생연도를 다시 확인해 주세요.")
        Integer birthYear,

        @NotNull(message = "출생월을 입력해 주세요.")
        @Min(value = 1, message = "출생월은 1월부터 12월까지 입력할 수 있습니다.")
        @Max(value = 12, message = "출생월은 1월부터 12월까지 입력할 수 있습니다.")
        Integer birthMonth,

        @NotNull(message = "성별을 선택해 주세요.")
        Gender gender
) {

    private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

    // 이름은 동화에 그대로 들어가므로 앞뒤 공백을 지운 값으로 검증하고 저장한다.
    public CreateChildRequest {
        name = name == null ? null : name.strip();
    }

    @AssertTrue(message = "출생연월은 이번 달까지 입력할 수 있습니다.")
    public boolean isBornByThisMonth() {
        // 비었거나 범위를 벗어난 값은 각 필드의 검증에서 거부한다.
        if (birthYear == null || birthMonth == null || birthMonth < 1 || birthMonth > 12) {
            return true;
        }
        YearMonth thisMonth = YearMonth.now(SERVICE_ZONE);
        return birthYear < thisMonth.getYear()
                || (birthYear == thisMonth.getYear() && birthMonth <= thisMonth.getMonthValue());
    }

    // 로그에 아이 정보가 남지 않게 한다.
    @Override
    public String toString() {
        return "CreateChildRequest[redacted]";
    }
}
