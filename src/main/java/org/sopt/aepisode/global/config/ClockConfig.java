package org.sopt.aepisode.global.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 별은 한국 시간 자정에 바뀐다. 서버 시간대가 달라도 날짜가 같도록 시간대를 고정한다.
@Configuration
public class ClockConfig {

	@Bean
	public Clock clock() {
		return Clock.system(ZoneId.of("Asia/Seoul"));
	}
}
