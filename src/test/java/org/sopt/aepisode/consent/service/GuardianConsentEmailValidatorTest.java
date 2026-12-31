package org.sopt.aepisode.consent.service;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sopt.aepisode.consent.dto.request.SendGuardianConsentEmailRequest;
import org.sopt.aepisode.consent.exception.ConsentErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GuardianConsentEmailValidatorTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;
    private static GuardianConsentEmailValidator emailValidator;

    @BeforeAll
    static void setUp() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
        emailValidator = new GuardianConsentEmailValidator(validator);
    }

    @AfterAll
    static void tearDown() {
        validatorFactory.close();
    }

    @Test
    void 이메일이_공백이면_기본_검증에서_거절한다() {
        var request = new SendGuardianConsentEmailRequest(" ", true);

        assertThat(validator.validate(request))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("email");
    }

    @Test
    void 보호자_체크값이_누락되면_기본_검증에서_거절한다() {
        var request = new SendGuardianConsentEmailRequest("parent@example.com", null);

        assertThat(validator.validate(request))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("isLegalGuardian");
    }

    @Test
    void 이메일_형식이_잘못되면_이메일_오류를_반환한다() {
        var request = new SendGuardianConsentEmailRequest("abc", true);

        assertThat(validator.validate(request)).isEmpty();
        assertThatThrownBy(() -> emailValidator.validate(request))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ConsentErrorCode.INVALID_EMAIL));
    }

    @Test
    void 보호자_체크값이_false이면_법정대리인_확인_오류를_반환한다() {
        var request = new SendGuardianConsentEmailRequest("parent@example.com", false);

        assertThat(validator.validate(request)).isEmpty();
        assertThatThrownBy(() -> emailValidator.validate(request))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ConsentErrorCode.LEGAL_GUARDIAN_CONFIRMATION_REQUIRED));
    }

    @Test
    void 이메일이_유효하고_보호자_확인을_마치면_검증을_통과한다() {
        var request = new SendGuardianConsentEmailRequest("parent@example.com", true);

        assertThat(validator.validate(request)).isEmpty();
        assertThatCode(() -> emailValidator.validate(request)).doesNotThrowAnyException();
    }
}
