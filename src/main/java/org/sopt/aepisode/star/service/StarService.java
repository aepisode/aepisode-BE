package org.sopt.aepisode.star.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.auth.exception.AuthErrorCode;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.guardian.service.GuardianService;
import org.sopt.aepisode.star.domain.StarEntry;
import org.sopt.aepisode.star.dto.GetStarsResponse;
import org.sopt.aepisode.star.exception.StarErrorCode;
import org.sopt.aepisode.star.repository.StarEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 자정마다 모든 보호자에게 지급하는 대신, 그날 별을 처음 확인할 때 지급한다.
// 그래서 남은 별을 읽는 메서드는 모두 먼저 refill을 불러야 한다.
@Service
@RequiredArgsConstructor
public class StarService {

	private final StarEntryRepository starEntryRepository;
	private final GuardianService guardianService;
	private final Clock clock;

	@Transactional
	public GetStarsResponse getStars(Long guardianId) {
		LocalDate today = refill(guardianId);
		return new GetStarsResponse(
				starEntryRepository.sumDeltaByGuardianId(guardianId),
				today.plusDays(1).atStartOfDay(clock.getZone()).toOffsetDateTime());
	}

	@Transactional
	public void checkHasStar(Long guardianId) {
		refill(guardianId);
		requireStar(guardianId);
	}

	// 별 확인과 차감 사이에 다른 요청이 끼어들면 별 1개로 두 번 제작할 수 있다. 보호자 행을 잠근 채로 함께 처리한다.
	// 제작 접수가 취소되면 차감도 취소돼야 하므로 접수하는 트랜잭션 안에서만 부를 수 있다.
	@Transactional(propagation = Propagation.MANDATORY)
	public void use(Long guardianId, Long productionId) {
		lockGuardian(guardianId);
		LocalDate today = refill(guardianId);
		requireStar(guardianId);
		starEntryRepository.save(StarEntry.use(guardianId, productionId, today, clock.instant()));
	}

	// 오늘 별을 먼저 맞추고 돌려준다. 순서를 바꾸면 자정이 지나 돌려준 별이 어제 별과 함께 소멸한다.
	// 제작 실패 저장과 함께 성공하거나 취소돼야 하므로 실패를 저장하는 트랜잭션 안에서만 부를 수 있다.
	@Transactional(propagation = Propagation.MANDATORY)
	public void refund(Long guardianId, Long productionId) {
		lockGuardian(guardianId);
		LocalDate today = refill(guardianId);
		starEntryRepository.save(StarEntry.refund(guardianId, productionId, today, clock.instant()));
	}

	private void requireStar(Long guardianId) {
		if (starEntryRepository.sumDeltaByGuardianId(guardianId) < 1) {
			throw new BusinessException(StarErrorCode.NO_STAR);
		}
	}

	private void lockGuardian(Long guardianId) {
		if (!guardianService.lockActiveGuardian(guardianId)) {
			throw new BusinessException(AuthErrorCode.INVALID_LOGIN);
		}
	}

	// 별을 맞춘 날짜를 돌려준다.
	private LocalDate refill(Long guardianId) {
		LocalDate today = LocalDate.now(clock);
		if (isRefilled(guardianId, today)) {
			return today;
		}
		// 동시에 온 요청이 함께 지급하지 않도록 보호자 행을 잠근 뒤 다시 확인한다.
		lockGuardian(guardianId);
		// 잠금을 기다리는 사이 자정이 지났을 수 있어 날짜도 다시 구한다.
		ZonedDateTime now = ZonedDateTime.now(clock);
		today = now.toLocalDate();
		if (isRefilled(guardianId, today)) {
			return today;
		}
		// 쓰지 않은 별은 넘어가지 않는다. 먼저 모두 소멸시켜야 반환으로 2개가 됐어도 1개로 맞는다.
		int remaining = Math.toIntExact(starEntryRepository.sumDeltaByGuardianId(guardianId));
		if (remaining > 0) {
			starEntryRepository.save(StarEntry.expiry(guardianId, remaining, today, now.toInstant()));
		}
		starEntryRepository.save(StarEntry.dailyGrant(guardianId, today, now.toInstant()));
		return today;
	}

	private boolean isRefilled(Long guardianId, LocalDate date) {
		return starEntryRepository.existsByEventKey(StarEntry.dailyGrantKey(guardianId, date));
	}
}
