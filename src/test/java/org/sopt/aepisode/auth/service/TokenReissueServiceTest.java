package org.sopt.aepisode.auth.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sopt.aepisode.auth.domain.AuthSession;
import org.sopt.aepisode.auth.domain.RefreshToken;
import org.sopt.aepisode.auth.domain.RefreshTokenStatus;
import org.sopt.aepisode.auth.dto.TokenPair;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.auth.exception.RefreshTokenReuseException;
import org.sopt.aepisode.auth.repository.AuthSessionRepository;
import org.sopt.aepisode.auth.repository.RefreshTokenRepository;
import org.sopt.aepisode.global.exception.BusinessException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TokenReissueServiceTest {

    private static final Long GUARDIAN_ID = 1L;
    private static final UUID SESSION_ID = UUID.randomUUID();
    private static final UUID TOKEN_ID = UUID.randomUUID();
    private static final UUID REPLACEMENT_ID = UUID.randomUUID();
    private static final UUID SUCCESSOR_ID = UUID.randomUUID();
    private static final UUID REQUEST_ID = UUID.randomUUID();
    private static final long EXPIRATION_SECONDS = 2592000;
    private static final String ACCESS_TOKEN = "test-access-token";

    @Mock
    private AuthSessionRepository authSessionRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AccessTokenService accessTokenService;

    private final RefreshTokenService refreshTokenService = new RefreshTokenService(EXPIRATION_SECONDS);
    private final String refreshToken = refreshTokenService.generateRefreshToken();
    private final String tokenHash = refreshTokenService.hashRefreshToken(refreshToken);
    private TokenReissueService tokenReissueService;

    @BeforeEach
    void setUp() {
        tokenReissueService = new TokenReissueService(
                authSessionRepository, refreshTokenRepository, accessTokenService, refreshTokenService, 30
        );
    }

    @Test
    void 활성_Refresh_Token으로_재발급하면_새_토큰을_연결하고_세션_만료_시각을_연장한다() {
        Instant expiresAt = Instant.now().plusSeconds(3600);
        AuthSession session = new AuthSession(GUARDIAN_ID, expiresAt);
        RefreshToken currentToken = createToken(expiresAt);
        stubLockedSession(session, currentToken);
        stubReplacement();
        doAnswer(invocation -> {
            assertThat(currentToken.getStatus()).isEqualTo(RefreshTokenStatus.USED);
            assertThat(currentToken.getRotationRequestId()).isEqualTo(REQUEST_ID);
            return null;
        }).when(refreshTokenRepository).flush();

        TokenPair tokens = tokenReissueService.reissue(refreshToken, REQUEST_ID);

        ArgumentCaptor<RefreshToken> replacementCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        InOrder order = inOrder(refreshTokenRepository, authSessionRepository, accessTokenService);
        order.verify(refreshTokenRepository).findSessionIdByTokenHash(tokenHash);
        order.verify(authSessionRepository).findForUpdateById(SESSION_ID);
        order.verify(refreshTokenRepository).findByTokenHash(tokenHash);
        order.verify(refreshTokenRepository).existsBySessionIdAndRotationRequestId(SESSION_ID, REQUEST_ID);
        order.verify(refreshTokenRepository).flush();
        order.verify(refreshTokenRepository).saveAndFlush(replacementCaptor.capture());
        order.verify(accessTokenService).issueAccessToken(GUARDIAN_ID, SESSION_ID);
        RefreshToken replacement = replacementCaptor.getValue();

        assertThat(tokens.accessToken()).isEqualTo(ACCESS_TOKEN);
        assertThat(tokens.refreshToken()).isNotEqualTo(refreshToken);
        assertThat(replacement.getTokenHash()).isEqualTo(refreshTokenService.hashRefreshToken(tokens.refreshToken()));
        assertThat(replacement.getTokenHash()).isNotEqualTo(tokens.refreshToken());
        assertThat(replacement.getSessionId()).isEqualTo(SESSION_ID);
        assertThat(replacement.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
        assertThat(replacement.getExpiresAt())
                .isEqualTo(replacement.getIssuedAt().plusSeconds(EXPIRATION_SECONDS))
                .isAfter(expiresAt);
        assertThat(currentToken.getUsedAt()).isEqualTo(replacement.getIssuedAt());
        assertThat(currentToken.getReplacedById()).isEqualTo(REPLACEMENT_ID);
        assertThat(currentToken.getExpiresAt()).isEqualTo(expiresAt);
        assertThat(session.getExpiresAt()).isEqualTo(replacement.getExpiresAt());
    }

    @Test
    void 설정된_Refresh_Token_만료_기간이_변경되면_세션도_동일한_만료_시각으로_갱신된다() {
        Instant expiresAt = Instant.now().plus(60, ChronoUnit.DAYS);
        AuthSession session = new AuthSession(GUARDIAN_ID, expiresAt);
        stubLockedSession(session, createToken(expiresAt));
        stubReplacement();

        tokenReissueService.reissue(refreshToken, REQUEST_ID);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).saveAndFlush(captor.capture());
        RefreshToken replacement = captor.getValue();
        assertThat(replacement.getExpiresAt()).isEqualTo(replacement.getIssuedAt().plusSeconds(EXPIRATION_SECONDS));
        assertThat(session.getExpiresAt()).isEqualTo(replacement.getExpiresAt());
    }

    @Test
    void 존재하지_않는_Refresh_Token으로는_재발급할_수_없다() {
        when(refreshTokenRepository.findSessionIdByTokenHash(tokenHash)).thenReturn(Optional.empty());

        assertInvalidRefreshToken();
        verifyNoInteractions(authSessionRepository);
    }

    @Test
    void 사용된_Refresh_Token을_다른_requestId로_제출하면_세션과_활성_토큰을_폐기한다() {
        Instant expiresAt = Instant.now().plusSeconds(3600);
        RefreshToken currentToken = createToken(expiresAt);
        UUID previousRequestId = UUID.randomUUID();
        currentToken.markUsed(Instant.now(), previousRequestId);
        AuthSession session = new AuthSession(GUARDIAN_ID, expiresAt);
        stubLockedSession(session, currentToken);
        RefreshToken activeToken = createSuccessor(Instant.now().minusSeconds(5), expiresAt);
        currentToken.linkReplacement(SUCCESSOR_ID);
        stubActiveToken(activeToken);

        assertReuseDetected(session, currentToken, activeToken);
        assertThat(currentToken.getRotationRequestId()).isEqualTo(previousRequestId);
        assertThat(session.getExpiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void 폐기된_Refresh_Token을_제출하면_세션과_활성_토큰을_폐기한다() {
        Instant expiresAt = Instant.now().plusSeconds(3600);
        RefreshToken currentToken = createToken(expiresAt);
        currentToken.revoke();
        AuthSession session = new AuthSession(GUARDIAN_ID, expiresAt);
        stubLockedSession(session, currentToken);
        RefreshToken activeToken = createSuccessor(Instant.now().minusSeconds(5), expiresAt);
        stubActiveToken(activeToken);

        assertReuseDetected(session, currentToken, activeToken);
    }

    @Test
    void 동일한_requestId로_허용_시간_이내에_재시도하면_만료_시각을_유지하며_후속_토큰을_교체한다() {
        Instant usedAt = Instant.now().minusSeconds(5);
        Instant expiresAt = usedAt.plusSeconds(EXPIRATION_SECONDS);
        RefreshToken currentToken = createToken(usedAt.plusSeconds(600));
        currentToken.markUsed(usedAt, REQUEST_ID);
        currentToken.linkReplacement(SUCCESSOR_ID);
        RefreshToken activeToken = createSuccessor(usedAt, expiresAt);
        AuthSession session = new AuthSession(GUARDIAN_ID, expiresAt);
        stubLockedSession(session, currentToken);
        when(refreshTokenRepository.findById(SUCCESSOR_ID)).thenReturn(Optional.of(activeToken));
        stubReplacement();
        doAnswer(invocation -> {
            assertThat(activeToken.getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
            return null;
        }).when(refreshTokenRepository).flush();

        TokenPair tokens = tokenReissueService.reissue(refreshToken, REQUEST_ID);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        InOrder order = inOrder(refreshTokenRepository, accessTokenService);
        order.verify(refreshTokenRepository).flush();
        order.verify(refreshTokenRepository).saveAndFlush(captor.capture());
        order.verify(accessTokenService).issueAccessToken(GUARDIAN_ID, SESSION_ID);
        RefreshToken replacement = captor.getValue();
        assertThat(tokens.accessToken()).isEqualTo(ACCESS_TOKEN);
        assertThat(tokens.refreshToken()).isNotEqualTo(refreshToken);
        assertThat(replacement.getTokenHash()).isEqualTo(refreshTokenService.hashRefreshToken(tokens.refreshToken()));
        assertThat(replacement.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
        assertThat(replacement.getExpiresAt()).isEqualTo(expiresAt);
        assertThat(currentToken.getUsedAt()).isEqualTo(usedAt);
        assertThat(currentToken.getRotationRequestId()).isEqualTo(REQUEST_ID);
        assertThat(currentToken.getReplacedById()).isEqualTo(REPLACEMENT_ID);
        assertThat(currentToken.getReuseDetectedAt()).isNull();
        assertThat(session.isRevoked()).isFalse();
        assertThat(session.getExpiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void 동일한_requestId라도_재시도_허용_시간이_지나면_세션을_폐기한다() {
        Instant usedAt = Instant.now().minusSeconds(45);
        Instant expiresAt = usedAt.plusSeconds(EXPIRATION_SECONDS);
        RefreshToken currentToken = createToken(expiresAt);
        currentToken.markUsed(usedAt, REQUEST_ID);
        currentToken.linkReplacement(SUCCESSOR_ID);
        RefreshToken activeToken = createSuccessor(usedAt, expiresAt);
        AuthSession session = new AuthSession(GUARDIAN_ID, expiresAt);
        stubLockedSession(session, currentToken);
        stubActiveToken(activeToken);

        assertReuseDetected(session, currentToken, activeToken);
        verify(refreshTokenRepository, never()).findById(SUCCESSOR_ID);
    }

    @Test
    void 후속_토큰이_이미_사용되었다면_허용_시간_이내라도_세션을_폐기한다() {
        Instant usedAt = Instant.now().minusSeconds(5);
        Instant expiresAt = usedAt.plusSeconds(EXPIRATION_SECONDS);
        RefreshToken currentToken = createToken(expiresAt);
        currentToken.markUsed(usedAt, REQUEST_ID);
        currentToken.linkReplacement(SUCCESSOR_ID);
        RefreshToken successor = createSuccessor(usedAt, expiresAt);
        successor.markUsed(usedAt.plusSeconds(1), UUID.randomUUID());
        RefreshToken activeToken = createSuccessor(usedAt.plusSeconds(1), expiresAt);
        ReflectionTestUtils.setField(activeToken, "id", UUID.randomUUID());
        successor.linkReplacement(activeToken.getId());
        AuthSession session = new AuthSession(GUARDIAN_ID, expiresAt);
        stubLockedSession(session, currentToken);
        when(refreshTokenRepository.findById(SUCCESSOR_ID)).thenReturn(Optional.of(successor));
        stubActiveToken(activeToken);

        assertReuseDetected(session, currentToken, activeToken);
        assertThat(successor.getStatus()).isEqualTo(RefreshTokenStatus.USED);
    }

    @Test
    void 만료된_Refresh_Token으로는_재발급할_수_없다() {
        Instant expiresAt = Instant.now().minusSeconds(1);
        stubLockedSession(new AuthSession(GUARDIAN_ID, expiresAt.plusSeconds(3600)), createToken(expiresAt));

        assertInvalidRefreshToken();
    }

    @Test
    void 세션이_폐기되었다면_활성_Refresh_Token으로도_재발급할_수_없다() {
        Instant expiresAt = Instant.now().plusSeconds(3600);
        AuthSession session = new AuthSession(GUARDIAN_ID, expiresAt);
        session.revoke(Instant.now(), "LOGOUT");
        stubLockedSession(session, createToken(expiresAt));

        assertInvalidRefreshToken();
        assertThat(session.getExpiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void 세션이_만료되었다면_활성_Refresh_Token으로도_재발급할_수_없다() {
        Instant expiresAt = Instant.now().minusSeconds(1);
        AuthSession session = new AuthSession(GUARDIAN_ID, expiresAt);
        stubLockedSession(session, createToken(expiresAt.plusSeconds(3600)));

        assertInvalidRefreshToken();
        assertThat(session.getExpiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void 동일_세션에서_이미_사용한_requestId로는_새로운_재발급을_할_수_없다() {
        Instant expiresAt = Instant.now().plusSeconds(3600);
        RefreshToken currentToken = createToken(expiresAt);
        AuthSession session = new AuthSession(GUARDIAN_ID, expiresAt);
        stubLockedSession(session, currentToken);
        when(refreshTokenRepository.existsBySessionIdAndRotationRequestId(SESSION_ID, REQUEST_ID)).thenReturn(true);

        assertInvalidRefreshToken();
        assertThat(currentToken.getStatus()).isEqualTo(RefreshTokenStatus.ACTIVE);
        assertThat(session.isRevoked()).isFalse();
        assertThat(session.getExpiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void requestId가_없으면_재발급을_시작하지_않는다() {
        assertThatThrownBy(() -> tokenReissueService.reissue(refreshToken, null))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(authSessionRepository, refreshTokenRepository, accessTokenService);
    }

    @Test
    void Refresh_Token_형식이_잘못되면_DB를_조회하지_않는다() {
        assertThatThrownBy(() -> tokenReissueService.reissue("invalid-token", REQUEST_ID))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_REFRESH_TOKEN));
        verifyNoInteractions(authSessionRepository, refreshTokenRepository, accessTokenService);
    }

    private RefreshToken createToken(Instant expiresAt) {
        RefreshToken token = new RefreshToken(SESSION_ID, tokenHash, Instant.now().minusSeconds(60), expiresAt);
        ReflectionTestUtils.setField(token, "id", TOKEN_ID);
        return token;
    }

    private RefreshToken createSuccessor(Instant issuedAt, Instant expiresAt) {
        String hash = refreshTokenService.hashRefreshToken(refreshTokenService.generateRefreshToken());
        RefreshToken token = new RefreshToken(SESSION_ID, hash, issuedAt, expiresAt);
        ReflectionTestUtils.setField(token, "id", SUCCESSOR_ID);
        return token;
    }

    private void stubActiveToken(RefreshToken token) {
        when(refreshTokenRepository.findAllBySessionIdAndStatus(SESSION_ID, RefreshTokenStatus.ACTIVE))
                .thenReturn(List.of(token));
    }

    private void stubLockedSession(AuthSession session, RefreshToken currentToken) {
        when(refreshTokenRepository.findSessionIdByTokenHash(tokenHash)).thenReturn(Optional.of(SESSION_ID));
        when(authSessionRepository.findForUpdateById(SESSION_ID)).thenReturn(Optional.of(session));
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(currentToken));
    }

    private void stubReplacement() {
        when(refreshTokenRepository.saveAndFlush(any(RefreshToken.class))).thenAnswer(invocation -> {
            RefreshToken replacement = invocation.getArgument(0);
            ReflectionTestUtils.setField(replacement, "id", REPLACEMENT_ID);
            return replacement;
        });
        when(accessTokenService.issueAccessToken(GUARDIAN_ID, SESSION_ID)).thenReturn(ACCESS_TOKEN);
    }

    private void assertInvalidRefreshToken() {
        assertThatThrownBy(() -> tokenReissueService.reissue(refreshToken, REQUEST_ID))
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_REFRESH_TOKEN));
        verify(refreshTokenRepository, never()).flush();
        verify(refreshTokenRepository, never()).saveAndFlush(any(RefreshToken.class));
        verifyNoInteractions(accessTokenService);
    }

    private void assertReuseDetected(AuthSession session, RefreshToken presentedToken, RefreshToken activeToken) {
        assertThatThrownBy(() -> tokenReissueService.reissue(refreshToken, REQUEST_ID))
                .isInstanceOfSatisfying(RefreshTokenReuseException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_REFRESH_TOKEN));
        assertThat(presentedToken.getReuseDetectedAt()).isNotNull();
        assertThat(session.getRevokedAt()).isEqualTo(presentedToken.getReuseDetectedAt());
        assertThat(session.getRevokeReason()).isEqualTo("REUSE_DETECTED");
        assertThat(activeToken.getStatus()).isEqualTo(RefreshTokenStatus.REVOKED);
        verify(refreshTokenRepository, never()).saveAndFlush(any(RefreshToken.class));
        verifyNoInteractions(accessTokenService);
    }
}
