package org.sopt.aepisode.script.infrastructure.openai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.sopt.aepisode.child.domain.Gender;
import org.sopt.aepisode.global.ai.exception.AiDisabledException;
import org.sopt.aepisode.script.ScriptFixtures;
import org.sopt.aepisode.script.domain.ScriptContent;
import org.sopt.aepisode.script.exception.ScriptAiException;
import org.sopt.aepisode.script.service.ContentSafetyChecker;
import org.sopt.aepisode.script.service.ScriptPrompt;
import org.sopt.aepisode.script.service.ScriptWriter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 실제 OpenAI 대신 가짜 서버로, 보내는 요청과 응답 처리를 확인한다.
@SpringBootTest(properties = {"script.safety.timeout=300ms", "spring.ai.openai.api-key=test-key"})
@ActiveProfiles("test")
@Transactional
class OpenAiScriptIntegrationTest {

	private record FakeResponse(int status, String body, long delayMillis, String retryAfter) {

		private FakeResponse(int status, String body, long delayMillis) {
			this(status, body, delayMillis, null);
		}
	}

	private static final Deque<FakeResponse> RESPONSES = new ArrayDeque<>();
	private static final List<String> REQUESTS = new CopyOnWriteArrayList<>();
	private static final HttpServer SERVER = startServer();
	private static final ScriptPrompt PROMPT = new ScriptPrompt("솔이", 4, Gender.FEMALE, "양치를 싫어해요");

	@Autowired
	private ScriptWriter scriptWriter;

	@Autowired
	private ContentSafetyChecker safetyChecker;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@DynamicPropertySource
	static void useFakeServer(DynamicPropertyRegistry registry) {
		registry.add("spring.ai.openai.base-url", () -> "http://localhost:" + SERVER.getAddress().getPort() + "/v1");
	}

	@BeforeEach
	void setUp() {
		RESPONSES.clear();
		REQUESTS.clear();
	}

	@AfterAll
	static void stopServer() {
		SERVER.stop(0);
	}

	@Test
	void 초안을_쓸_때_정한_모델과_아이_정보와_고민을_보낸다() {
		reply("초안");

		assertThat(scriptWriter.write(PROMPT)).isEqualTo("초안");

		JsonNode request = jsonMapper.readTree(REQUESTS.getFirst());
		assertThat(request.get("model").asString()).isEqualTo("gpt-6.2-sol");
		assertThat(request.get("reasoning_effort").asString()).isEqualTo("low");
		assertThat(request.get("messages").toString())
				.contains("주인공: 솔이, 만 4세(ageGroup은 4-5), 여자아이").contains("고민: 양치를 싫어해요")
				.contains("{아이이름}라면 어떻게 할래?").doesNotContain("{input}");
	}

	@Test
	void 검수할_때_앞의_대화를_함께_보내고_JSON을_대본으로_읽는다() {
		reply("```json\n" + jsonMapper.writeValueAsString(ScriptFixtures.content()) + "\n```");

		ScriptContent content = scriptWriter.review(PROMPT, "초안");

		assertThat(content).isEqualTo(ScriptFixtures.content());
		JsonNode messages = jsonMapper.readTree(REQUESTS.getFirst()).get("messages");
		assertThat(messages.size()).isEqualTo(3);
		assertThat(messages.get(1).get("role").asString()).isEqualTo("assistant");
	}

	@ParameterizedTest
	@ValueSource(strings = {"죄송하지만 쓸 수 없어요", "{\"title\": ", "{\"title\": \"제목만\"}"})
	void 대본_형식이_아니면_다시_시도할_수_있는_오류다(String text) {
		reply(text);

		assertAiError(() -> scriptWriter.review(PROMPT, "초안"), true);
	}

	@ParameterizedTest
	@CsvSource({"400,false", "401,false", "429,true", "500,true", "503,true"})
	void 오류_응답은_한_번만_부르고_다시_해도_되는지_구분한다(int status, boolean retryable) {
		RESPONSES.add(new FakeResponse(status, "{\"error\":{\"message\":\"양치를 싫어해요\"}}", 0));

		assertAiError(() -> scriptWriter.write(PROMPT), retryable);
		assertThat(REQUESTS).hasSize(1);
	}

	@ParameterizedTest
	@CsvSource({"429,7,7", "429,0,0", "503,7,7", "429,60,60", "429,,3", "500,Wed,3"})
	void 오류_응답이_알려_준_시간만큼_기다리고_없으면_3초_기다린다(int status, String retryAfter, long seconds) {
		RESPONSES.add(new FakeResponse(status, "{}", 0, retryAfter));

		assertThatThrownBy(() -> scriptWriter.write(PROMPT)).isInstanceOfSatisfying(ScriptAiException.class,
				exception -> {
					assertThat(exception.isRetryable()).isTrue();
					assertThat(exception.getRetryDelay()).isEqualTo(Duration.ofSeconds(seconds));
				});
	}

	@ParameterizedTest
	@CsvSource({"429,61", "503,3600"})
	void 오류_응답이_60초_넘게_기다리라고_하면_다시_부르지_않는다(int status, String retryAfter) {
		RESPONSES.add(new FakeResponse(status, "{}", 0, retryAfter));

		assertAiError(() -> scriptWriter.write(PROMPT), false);
	}

	@Test
	void 안전_확인은_더_싼_모델로_하고_결과를_그대로_돌려준다() {
		reply("{\"safe\": true}");
		reply("{\"safe\": false}");

		assertThat(safetyChecker.isSafeWorry("양치를 싫어해요")).isTrue();
		assertThat(safetyChecker.isSafeScript(ScriptFixtures.content())).isFalse();
		assertThat(jsonMapper.readTree(REQUESTS.getFirst()).get("model").asString()).isEqualTo("gpt-6-luna");
		assertThat(REQUESTS.get(1)).contains("그냥 자요 질문").contains("b2 장면이에요.").contains("c1 그림 설명")
				.contains("4세 여자아이, 노란 잠옷").contains("욕실").contains("하얀 세면대");
	}

	@Test
	void 안전_확인_결과가_빠졌으면_안전하다고_보지_않는다() {
		reply("{}");

		assertAiError(() -> safetyChecker.isSafeWorry("양치를 싫어해요"), true);
	}

	@Test
	void 정한_시간_안에_답이_없으면_기다리지_않고_실패한다() {
		RESPONSES.add(new FakeResponse(200, completion("{\"safe\": true}"), 3_000));

		long startedAt = System.nanoTime();
		assertAiError(() -> safetyChecker.isSafeWorry("양치를 싫어해요"), true);
		assertThat(System.nanoTime() - startedAt).isLessThan(2_500_000_000L);
	}

	@Test
	void AI를_꺼_두면_외부로_요청을_보내지_않는다() {
		jdbcTemplate.update("UPDATE app_setting SET enabled = false WHERE setting_key = 'AI_GENERATION_ENABLED'");

		assertThatThrownBy(() -> scriptWriter.write(PROMPT)).isInstanceOf(AiDisabledException.class);
		assertThat(REQUESTS).isEmpty();
	}

	private void assertAiError(ThrowingCallable call, boolean retryable) {
		assertThatThrownBy(call).isInstanceOfSatisfying(ScriptAiException.class, exception -> {
			assertThat(exception.isRetryable()).isEqualTo(retryable);
			// 로그에 남을 수 있는 메시지에 고민이 들어가면 안 된다.
			assertThat(exception.getMessage()).doesNotContain("양치");
			assertThat(exception.getCause()).isNull();
		});
	}

	private void reply(String text) {
		RESPONSES.add(new FakeResponse(200, completion(text), 0));
	}

	private String completion(String text) {
		return """
				{"id":"chatcmpl-test","object":"chat.completion","created":1,"model":"test","choices":[
				{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":%s,"refusal":null}}],
				"usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}
				""".formatted(jsonMapper.writeValueAsString(text));
	}

	private static HttpServer startServer() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
			server.setExecutor(Executors.newCachedThreadPool(Thread.ofPlatform().daemon().factory()));
			server.createContext("/", exchange -> {
				REQUESTS.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
				FakeResponse response = RESPONSES.poll();
				if (response == null) {
					response = new FakeResponse(418, "{}", 0);
				}
				try {
					Thread.sleep(response.delayMillis());
				} catch (InterruptedException exception) {
					Thread.currentThread().interrupt();
				}
				byte[] body = response.body().getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/json");
				if (response.retryAfter() != null) {
					exchange.getResponseHeaders().add("Retry-After", response.retryAfter());
				}
				exchange.sendResponseHeaders(response.status(), body.length);
				exchange.getResponseBody().write(body);
				exchange.close();
			});
			server.start();
			return server;
		} catch (IOException exception) {
			throw new IllegalStateException(exception);
		}
	}
}
