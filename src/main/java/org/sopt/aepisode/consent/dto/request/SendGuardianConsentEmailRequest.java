package org.sopt.aepisode.consent.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record SendGuardianConsentEmailRequest(
        @NotBlank(message = "보호자 이메일을 입력해 주세요.")
        @Email(groups = EmailFormat.class, regexp = "^[^@\\s]+@[^@\\s.]+(?:\\.[^@\\s.]+)+$",
                message = "올바른 이메일 주소를 입력해 주세요.")
        String email,

        @NotNull(message = "법정대리인 확인 여부를 입력해 주세요.")
        Boolean isLegalGuardian
) {
    public interface EmailFormat {}

    @Override
    public String toString() {
        return "SendGuardianConsentEmailRequest[redacted]";
    }
}
