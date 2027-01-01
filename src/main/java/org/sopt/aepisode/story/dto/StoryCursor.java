package org.sopt.aepisode.story.dto;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.global.exception.CommonErrorCode;

public record StoryCursor(Instant completedAt, long storyId) {

    // 음수를 받지 않아 DB가 저장할 수 없는 과거 시각이 조회 조건에 들어가지 않는다.
    private static final Pattern FORMAT = Pattern.compile("([0-9]{1,19}):([0-9]{1,19})");

    // DB가 시각을 마이크로초까지 저장한다. 밀리초로 줄이면 다음 페이지에서 동화가 겹치거나 빠진다.
    public String encode() {
        String value = ChronoUnit.MICROS.between(Instant.EPOCH, completedAt) + ":" + storyId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    public static StoryCursor decode(String cursor) {
        try {
            String value = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            Matcher matcher = FORMAT.matcher(value);
            if (!matcher.matches()) {
                throw new BusinessException(CommonErrorCode.INVALID_INPUT);
            }
            Instant completedAt = Instant.EPOCH.plus(Long.parseLong(matcher.group(1)), ChronoUnit.MICROS);
            return new StoryCursor(completedAt, Long.parseLong(matcher.group(2)));
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        }
    }
}
