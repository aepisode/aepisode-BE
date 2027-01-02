package org.sopt.aepisode.script.infrastructure;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.sopt.aepisode.script.service.ScriptGenerationRequester;
import org.sopt.aepisode.script.service.ScriptGenerationService;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

// TODO: SQS와 Worker가 준비되면 scriptId를 메시지로 보내는 구현으로 바꾼다. Worker는 generate(scriptId)만 부르면 된다.
//  지금은 큐가 없어서 같은 서버 안에서 실행한다. 서버가 꺼지면 작업이 사라지고, 멈춘 대본은 ScriptStore가 실패로 바꾼다.
@Component
@Profile({"local", "test"})
public class InProcessScriptGenerationRequester implements ScriptGenerationRequester, DisposableBean {

	private static final int THREADS = 2;
	private static final int MAX_WAITING = 20;

	private final ScriptGenerationService scriptGenerationService;
	private final ExecutorService executor = new ThreadPoolExecutor(
			THREADS, THREADS, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(MAX_WAITING),
			Thread.ofPlatform().name("script-generation-", 0).factory());

	public InProcessScriptGenerationRequester(ScriptGenerationService scriptGenerationService) {
		this.scriptGenerationService = scriptGenerationService;
	}

	@Override
	public void request(Long scriptId) {
		executor.execute(() -> scriptGenerationService.generate(scriptId));
	}

	@Override
	public void destroy() {
		executor.shutdownNow();
	}
}
