package org.sopt.aepisode.story.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.CommonErrorCode;

class StoryCursorTest {

    @Test
    void 커서를_변환했다가_되돌리면_마이크로초와_ID가_유지된다() {
        StoryCursor cursor = new StoryCursor(Instant.parse("2027-01-01T00:00:00.123456Z"), 81L);

        assertThat(StoryCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void 커서는_주소에_그대로_넣을_수_있는_문자로만_만들어진다() {
        String encoded = new StoryCursor(Instant.parse("2027-01-01T00:00:00.123456Z"), 81L).encode();

        assertThat(encoded).matches("[A-Za-z0-9_-]+");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "%%%", "가나다"})
    void Base64_형식이_아니거나_비어_있으면_잘못된_입력으로_거부한다(String cursor) {
        assertInvalid(cursor);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "81",
            "{\"id\":81}",
            "1:2:3",
            ":81",
            "1:",
            "abc:81",
            "-1:81",
            "1:-81",
            "9999999999999999999:81",
            "1:9999999999999999999"
    })
    void 내용이_완성_시각과_ID가_아니면_잘못된_입력으로_거부한다(String value) {
        assertInvalid(Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8)));
    }

    private void assertInvalid(String cursor) {
        assertThatThrownBy(() -> StoryCursor.decode(cursor))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
    }
}
