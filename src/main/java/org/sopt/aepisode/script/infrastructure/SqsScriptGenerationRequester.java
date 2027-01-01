package org.sopt.aepisode.script.infrastructure;

import io.awspring.cloud.sqs.operations.SqsTemplate;
import lombok.RequiredArgsConstructor;
import org.sopt.aepisode.script.service.ScriptGenerationRequester;

@RequiredArgsConstructor
public class SqsScriptGenerationRequester implements ScriptGenerationRequester {

	private final SqsTemplate sqsTemplate;
	private final String queueName;

	@Override
	public void request(Long scriptId) {
		// ScriptService가 발행 실패를 처리할 수 있도록 전송 결과를 기다린다.
		sqsTemplate.send(queueName, new ScriptGenerationMessage(scriptId));
	}
}
