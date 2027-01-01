package org.sopt.aepisode.script.infrastructure;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.awspring.cloud.sqs.operations.SqsTemplate;
import org.junit.jupiter.api.Test;

class SqsScriptGenerationRequesterTest {

	private static final String QUEUE = "script-test";

	private final SqsTemplate template = mock(SqsTemplate.class);
	private final SqsScriptGenerationRequester requester = new SqsScriptGenerationRequester(template, QUEUE);

	@Test
	void 지정한_큐에_작업_종류와_대본_ID를_발행한다() {
		requester.request(123L);

		verify(template).send(QUEUE, new ScriptGenerationMessage("SCRIPT_GENERATION", 123L));
	}

	@Test
	void 발행에_실패하면_호출자에게_예외를_전파한다() {
		RuntimeException failure = new IllegalStateException();
		when(template.send(QUEUE, ScriptGenerationMessage.of(123L))).thenThrow(failure);

		assertThatThrownBy(() -> requester.request(123L)).isSameAs(failure);
	}
}
