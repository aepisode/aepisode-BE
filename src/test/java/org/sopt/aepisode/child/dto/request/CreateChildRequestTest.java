package org.sopt.aepisode.child.dto.request;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.child.domain.Gender;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CreateChildRequestTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        validatorFactory.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"준", "하준", "가나다라마바사아자차", "Ha Jun", "🐰🐰🐰🐰🐰🐰🐰🐰🐰🐰"})
    void 이름이_1자에서_10자면_통과한다(String name) {
        assertThat(violatedFields(new CreateChildRequest(name, 2021, 5, Gender.MALE))).isEmpty();
    }

    @Test
    void 이름의_앞뒤_공백은_지우고_글자_수를_센다() {
        CreateChildRequest request = new CreateChildRequest("  가나다라마바사아자차\u3000", 2021, 5, Gender.MALE);

        assertThat(request.name()).isEqualTo("가나다라마바사아자차");
        assertThat(violatedFields(request)).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\u3000", "가나다라마바사아자차카", "하\n준", "하\u0000준"})
    void 이름이_비었거나_10자를_넘거나_제어_문자가_있으면_거부한다(String name) {
        assertThat(violatedFields(new CreateChildRequest(name, 2021, 5, Gender.MALE))).containsExactly("name");
    }

    @ParameterizedTest
    @CsvSource({"1900,1", "2017,12", "2024,1", "2026,12"})
    void 나이와_관계없이_통과한다(int birthYear, int birthMonth) {
        assertThat(violatedFields(new CreateChildRequest("하준", birthYear, birthMonth, Gender.FEMALE))).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, 1899})
    void 출생연도가_없거나_1900년보다_빠르면_거부한다(Integer birthYear) {
        assertThat(violatedFields(new CreateChildRequest("하준", birthYear, 5, Gender.MALE)))
                .containsExactly("birthYear");
    }

    @Test
    void 이번_달에_태어났으면_통과한다() {
        YearMonth thisMonth = YearMonth.now(ZoneId.of("Asia/Seoul"));

        assertThat(violatedFields(new CreateChildRequest(
                "하준", thisMonth.getYear(), thisMonth.getMonthValue(), Gender.MALE))).isEmpty();
    }

    @Test
    void 아직_오지_않은_달이면_거부한다() {
        YearMonth nextMonth = YearMonth.now(ZoneId.of("Asia/Seoul")).plusMonths(1);

        assertThat(violatedFields(new CreateChildRequest(
                "하준", nextMonth.getYear(), nextMonth.getMonthValue(), Gender.MALE)))
                .containsExactly("bornByThisMonth");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, 13})
    void 출생월이_없거나_범위를_벗어나면_거부한다(Integer birthMonth) {
        assertThat(violatedFields(new CreateChildRequest("하준", 2021, birthMonth, Gender.MALE)))
                .containsExactly("birthMonth");
    }

    @Test
    void 성별이_없으면_거부한다() {
        assertThat(violatedFields(new CreateChildRequest("하준", 2021, 5, null))).containsExactly("gender");
    }

    @Test
    void 문자열로_바꿔도_아이_정보가_드러나지_않는다() {
        assertThat(new CreateChildRequest("하준", 2021, 5, Gender.MALE).toString())
                .doesNotContain("하준", "2021", "MALE");
    }

    private List<String> violatedFields(CreateChildRequest request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .toList();
    }
}
