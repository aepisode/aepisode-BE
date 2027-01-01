package org.sopt.aepisode.script.infrastructure;

import io.awspring.cloud.sqs.operations.SqsTemplate;
import org.sopt.aepisode.script.service.ScriptGenerationRequester;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

@Component
@Profile({"dev", "prod"})
public class SqsScriptGenerationRequester implements ScriptGenerationRequester {

	private final SqsTemplate sqsTemplate;
	private final String queueName;

	public SqsScriptGenerationRequester(SqsTemplate sqsTemplate, @Value("${script.generation-queue}") String queueName) {
		Assert.hasText(queueName, "대본 생성 큐를 설정해 주세요.");
		this.sqsTemplate = sqsTemplate;
		this.queueName = queueName;
	}

	@Override
	public void request(Long scriptId) {
		// ScriptService가 발행 실패를 처리할 수 있도록 전송 결과를 기다린다.
		sqsTemplate.send(queueName, ScriptGenerationMessage.of(scriptId));
	}
}
