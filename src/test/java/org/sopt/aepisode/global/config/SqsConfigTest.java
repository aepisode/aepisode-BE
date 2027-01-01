package org.sopt.aepisode.global.config;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static java.util.concurrent.CompletableFuture.failedFuture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.awspring.cloud.autoconfigure.sqs.SqsAutoConfiguration;
import io.awspring.cloud.sqs.config.SqsMessageListenerContainerFactory;
import io.awspring.cloud.sqs.listener.MessageListenerContainerRegistry;
import io.awspring.cloud.sqs.listener.QueueNotFoundStrategy;
import io.awspring.cloud.sqs.listener.SqsContainerOptions;
import io.awspring.cloud.sqs.listener.SqsMessageListenerContainer;
import io.awspring.cloud.sqs.listener.acknowledgement.handler.AcknowledgementMode;
import io.awspring.cloud.sqs.operations.SqsTemplate;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.sopt.aepisode.script.infrastructure.ScriptGenerationWorker;
import org.sopt.aepisode.script.service.ScriptGenerationService;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.model.CreateQueueRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageBatchRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageBatchResponse;
import software.amazon.awssdk.services.sqs.model.DeleteMessageBatchResultEntry;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.QueueDoesNotExistException;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

class SqsConfigTest {

	private final SqsAsyncClient client = mock(SqsAsyncClient.class);
	private final ScriptGenerationService service = mock(ScriptGenerationService.class);
	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withInitializer(context -> {
				var sources = context.getEnvironment().getPropertySources();
				sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
				sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
				new ConfigDataApplicationContextInitializer().initialize(context);
			})
			.withConfiguration(AutoConfigurations.of(SqsAutoConfiguration.class));

	@ParameterizedTest
	@ValueSource(strings = {"local", "test"})
	void 기본_설정에서는_SQS_클라이언트와_리스너를_등록하지_않는다(String profile) {
		contextRunner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
			assertThat(context).hasNotFailed()
					.doesNotHaveBean(SqsAsyncClient.class)
					.doesNotHaveBean(SqsTemplate.class)
					.doesNotHaveBean(SqsMessageListenerContainerFactory.class);
		});
	}

	@Test
	void 발행할_큐가_없으면_생성하지_않고_실패한다() {
		QueueDoesNotExistException missing = QueueDoesNotExistException.builder().message("missing").build();
		when(client.getQueueUrl(any(GetQueueUrlRequest.class))).thenReturn(failedFuture(missing));

		withSqs().run(context -> {
			SqsTemplate template = context.getBean(SqsTemplate.class);
			assertThatThrownBy(() -> template.send("missing", "test")).hasRootCause(missing);
			verify(client, never()).createQueue(any(CreateQueueRequest.class));
		});
	}

	@Test
	void 수신할_큐가_없으면_생성하지_않고_리스너_시작에_실패한다() {
		QueueDoesNotExistException missing = QueueDoesNotExistException.builder().message("missing").build();
		when(client.getQueueUrl(any(GetQueueUrlRequest.class))).thenReturn(failedFuture(missing));

		withWorker("missing").run(context -> {
			assertThat(context).hasFailed();
			assertThat(context.getStartupFailure()).hasRootCause(missing);
			verify(client, never()).createQueue(any(CreateQueueRequest.class));
		});
	}

	@Test
	void 리스너는_정상_처리한_메시지만_삭제한다() {
		doThrow(new IllegalStateException()).when(service).generate(2L);
		ReceiveMessageResponse batch = ReceiveMessageResponse.builder().messages(
				message("success", "{\"jobType\":\"SCRIPT_GENERATION\",\"scriptId\":1}"),
				message("failure", "{\"jobType\":\"SCRIPT_GENERATION\",\"scriptId\":2}"),
				message("invalid", "{\"jobType\":\"SCRIPT_GENERATION\",\"scriptId\":null}"),
				message("missing", "{\"jobType\":\"SCRIPT_GENERATION\"}"),
				message("missing-type", "{\"scriptId\":3}"),
				message("wrong-type", "{\"jobType\":\"STORY_PRODUCTION\",\"scriptId\":4}"),
				message("malformed", "{")).build();
		// 첫 수신 이후에는 빈 큐의 긴 폴링을 모사한다.
		when(client.receiveMessage(any(ReceiveMessageRequest.class))).thenReturn(completedFuture(batch))
				.thenAnswer(call -> CompletableFuture.supplyAsync(() -> ReceiveMessageResponse.builder().build(),
						CompletableFuture.delayedExecutor(100, TimeUnit.MILLISECONDS)));
		when(client.deleteMessageBatch(any(DeleteMessageBatchRequest.class))).thenAnswer(call -> {
			DeleteMessageBatchRequest request = call.getArgument(0);
			return completedFuture(DeleteMessageBatchResponse.builder().successful(request.entries().stream()
					.map(entry -> DeleteMessageBatchResultEntry.builder().id(entry.id()).build()).toList()).build());
		});

		withWorker("https://sqs.us-east-1.amazonaws.com/123456789012/test").run(context -> {
			var registry = context.getBean(MessageListenerContainerRegistry.class);
			var container = (SqsMessageListenerContainer<?>) registry.getListenerContainers().iterator().next();
			SqsContainerOptions options = container.getContainerOptions();
			assertThat(options.getQueueNotFoundStrategy()).isEqualTo(QueueNotFoundStrategy.FAIL);
			assertThat(options.getAcknowledgementMode()).isEqualTo(AcknowledgementMode.ON_SUCCESS);
			await().untilAsserted(() -> verify(client).deleteMessageBatch(any(DeleteMessageBatchRequest.class)));
		});

		verify(service).generate(1L);
		verify(service).generate(2L);
		verifyNoMoreInteractions(service);
		ArgumentCaptor<DeleteMessageBatchRequest> deletion = ArgumentCaptor.forClass(DeleteMessageBatchRequest.class);
		verify(client).deleteMessageBatch(deletion.capture());
		assertThat(deletion.getValue().entries()).extracting(entry -> entry.receiptHandle()).containsExactly("success");
	}

	private ApplicationContextRunner withSqs() {
		return contextRunner.withPropertyValues("spring.cloud.aws.sqs.enabled=true")
				.withBean(SqsAsyncClient.class, () -> client);
	}

	private ApplicationContextRunner withWorker(String queue) {
		return withSqs().withPropertyValues("script.generation-queue=" + queue)
				.withBean(ScriptGenerationService.class, () -> service)
				.withBean(LocalValidatorFactoryBean.class)
				.withBean(ScriptGenerationWorker.class);
	}

	private Message message(String receiptHandle, String body) {
		return Message.builder().messageId(UUID.randomUUID().toString()).receiptHandle(receiptHandle).body(body).build();
	}
}
