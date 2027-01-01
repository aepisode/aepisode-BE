package org.sopt.aepisode.child.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.CodePointLength;
import org.sopt.aepisode.child.domain.Gender;

public record CreateChildRequest(
        // DB와 같은 기준으로 세도록 @Size 대신 쓴다. @Size는 이모지 하나를 두 글자로 센다.
        @NotBlank(message = "아이 이름을 입력해 주세요.")
        @CodePointLength(max = 10, message = "아이 이름은 10자까지 입력할 수 있습니다.")
        @Pattern(regexp = "\\P{Cc}*", message = "아이 이름에 사용할 수 없는 문자가 있습니다.")
        String name,

        @NotNull(message = "출생연도를 입력해 주세요.")
        @Min(value = 2018, message = "출생연도는 2018년부터 2023년까지 입력할 수 있습니다.")
        @Max(value = 2023, message = "출생연도는 2018년부터 2023년까지 입력할 수 있습니다.")
        Integer birthYear,

        @NotNull(message = "출생월을 입력해 주세요.")
        @Min(value = 1, message = "출생월은 1월부터 12월까지 입력할 수 있습니다.")
        @Max(value = 12, message = "출생월은 1월부터 12월까지 입력할 수 있습니다.")
        Integer birthMonth,

        @NotNull(message = "성별을 선택해 주세요.")
        Gender gender
) {

    // 이름은 동화에 그대로 들어가므로 앞뒤 공백을 지운 값으로 검증하고 저장한다.
    public CreateChildRequest {
        name = name == null ? null : name.strip();
    }

    // 로그에 아이 정보가 남지 않게 한다.
    @Override
    public String toString() {
        return "CreateChildRequest[redacted]";
    }
}
