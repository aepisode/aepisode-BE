package org.sopt.aepisode.script.infrastructure.openai;

import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIServiceException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.global.ai.client.AiClient;
import org.sopt.aepisode.global.ai.exception.AiDisabledException;
import org.sopt.aepisode.script.config.ScriptProperties.AiModel;
import org.sopt.aepisode.script.exception.ScriptAiException;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
class OpenAiTextClient {

	private static final int MAX_OUTPUT_TOKENS = 30_000;
	private static final int REQUEST_TIMEOUT = 408;
	private static final int TOO_MANY_REQUESTS = 429;
	private static final int SERVER_ERROR = 500;

	private final AiClient aiClient;
	private final ChatModel chatModel;
	private final JsonMapper jsonMapper;

	String call(AiModel model, List<Message> messages) {
		OpenAiChatOptions options = OpenAiChatOptions.builder()
				.model(model.model())
				.reasoningEffort(model.reasoningEffort())
				.maxCompletionTokens(MAX_OUTPUT_TOKENS)
				.timeout(model.timeout())
				.build();
		ChatResponse response;
		try {
			response = aiClient.call(() -> chatModel.call(new Prompt(messages, options)));
		} catch (AiDisabledException exception) {
			throw exception;
		} catch (OpenAIServiceException exception) {
			int status = exception.statusCode();
			boolean retryable = status == REQUEST_TIMEOUT || status == TOO_MANY_REQUESTS || status >= SERVER_ERROR;
			// 공급자 예외에는 요청 내용이 섞일 수 있어 원인으로 넘기지 않고 상태 코드만 남긴다.
			throw new ScriptAiException("OpenAI 오류 응답: " + status, retryable);
		} catch (OpenAIIoException exception) {
			throw new ScriptAiException("OpenAI 연결 실패 또는 시간 초과", true);
		} catch (RuntimeException exception) {
			throw new ScriptAiException("OpenAI 호출 실패: " + exception.getClass().getSimpleName(), false);
		}
		return textOf(response);
	}

	<T> T parse(String text, Class<T> type) {
		// JSON만 달라고 해도 앞뒤에 ```json 같은 표시가 붙을 수 있어 중괄호 안쪽만 읽는다.
		int start = text.indexOf('{');
		int end = text.lastIndexOf('}');
		if (start < 0 || end < start) {
			throw new ScriptAiException("AI 응답이 JSON이 아님", true);
		}
		try {
			return jsonMapper.readValue(text.substring(start, end + 1), type);
		} catch (JacksonException exception) {
			throw new ScriptAiException("AI 응답 JSON을 읽을 수 없음", true);
		}
	}

	private String textOf(ChatResponse response) {
		Generation result = response == null ? null : response.getResult();
		String text = result == null ? null : result.getOutput().getText();
		if (text == null || text.isBlank()) {
			throw new ScriptAiException("AI 응답이 비어 있음", true);
		}
		return text;
	}
}
