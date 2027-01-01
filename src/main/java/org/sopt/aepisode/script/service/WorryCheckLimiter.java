package org.sopt.aepisode.script.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.sopt.aepisode.global.exception.BusinessException;
import org.sopt.aepisode.script.config.ScriptProperties;
import org.sopt.aepisode.script.exception.ScriptErrorCode;
import org.springframework.stereotype.Component;

// 서버 한 대를 기준으로 메모리에 센다. 서버를 여러 대로 늘리면 함께 쓰는 저장소로 옮겨야 한다.
@Component
public class WorryCheckLimiter {

	private static final Duration WINDOW = Duration.ofMinutes(1);
	private static final int CLEANUP_SIZE = 1_000;

	private final Map<Long, Deque<Instant>> checksByGuardian = new ConcurrentHashMap<>();
	private final int limit;

	public WorryCheckLimiter(ScriptProperties properties) {
		this.limit = properties.worryChecksPerMinute();
	}

	public void acquire(Long guardianId) {
		acquire(guardianId, Instant.now());
	}

	void acquire(Long guardianId, Instant now) {
		if (checksByGuardian.size() > CLEANUP_SIZE) {
			checksByGuardian.keySet().forEach(id -> checksByGuardian.computeIfPresent(id, (key, checks) -> {
				removeExpired(checks, now);
				return checks.isEmpty() ? null : checks;
			}));
		}
		// compute 안에서 확인과 추가를 함께 해야 동시에 온 요청도 제한을 넘지 않는다.
		checksByGuardian.compute(guardianId, (key, existing) -> {
			Deque<Instant> checks = existing == null ? new ArrayDeque<>() : existing;
			removeExpired(checks, now);
			if (checks.size() >= limit) {
				throw new BusinessException(ScriptErrorCode.TOO_MANY_WORRY_CHECKS);
			}
			checks.addLast(now);
			return checks;
		});
	}

	private void removeExpired(Deque<Instant> checks, Instant now) {
		while (!checks.isEmpty() && !checks.peekFirst().isAfter(now.minus(WINDOW))) {
			checks.removeFirst();
		}
	}
}
