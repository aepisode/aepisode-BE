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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.awspring.cloud.autoconfigure.sqs.SqsAutoConfiguration;
import io.awspring.cloud.sqs.config.SqsMessageListenerContainerFactory;
import io.awspring.cloud.sqs.listener.MessageListenerContainerRegistry;
import io.awspring.cloud.sqs.listener.QueueNotFoundStrategy;
import io.awspring.cloud.sqs.listener.SqsContainerOptions;
import io.awspring.cloud.sqs.listener.SqsMessageListenerContainer;
import io.awspring.cloud.sqs.listener.acknowledgement.AcknowledgementResultCallback;
import io.awspring.cloud.sqs.listener.acknowledgement.handler.AcknowledgementMode;
import io.awspring.cloud.sqs.operations.SqsTemplate;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.sopt.aepisode.script.infrastructure.InProcessScriptGenerationRequester;
import org.sopt.aepisode.script.infrastructure.ScriptGenerationMessage;
import org.sopt.aepisode.script.infrastructure.ScriptGenerationWorker;
import org.sopt.aepisode.script.infrastructure.SqsScriptGenerationRequester;
import org.sopt.aepisode.script.service.ScriptGenerationRequester;
import org.sopt.aepisode.script.service.ScriptGenerationService;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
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

	private static final String QUEUE_URL = "https://sqs.us-east-1.amazonaws.com/123456789012/";

	private final SqsAsyncClient client = mock(SqsAsyncClient.class);
	private final ScriptGenerationService service = mock(ScriptGenerationService.class);
	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withInitializer(context -> {
				var sources = context.getEnvironment().getPropertySources();
				sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
				sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
				new ConfigDataApplicationContextInitializer().initialize(context);
			})
			.withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class, SqsAutoConfiguration.class));

	@ParameterizedTest
	@ValueSource(strings = {"local", "test"})
	void 기본_설정에서는_SQS_클라이언트와_리스너를_등록하지_않는다(String profile) {
		withProfile(profile).run(context -> {
			assertThat(context).hasNotFailed()
					.hasSingleBean(ScriptGenerationRequester.class)
					.hasSingleBean(InProcessScriptGenerationRequester.class)
					.doesNotHaveBean(ScriptGenerationWorker.class)
					.doesNotHaveBean(SqsAsyncClient.class)
					.doesNotHaveBean(SqsTemplate.class)
					.doesNotHaveBean(SqsMessageListenerContainerFactory.class);
		});
	}

	@ParameterizedTest
	@CsvSource({"dev, script-dev", "prod, script-prod"})
	void 서버에서는_발행자와_리스너가_환경별_대본_큐를_함께_사용한다(String profile, String queue) {
		when(client.receiveMessage(any(ReceiveMessageRequest.class))).thenAnswer(call -> emptyPoll());
		SqsTemplate template = mock(SqsTemplate.class);
		withProfile(profile).withBean(SqsAsyncClient.class, () -> client)
				.withBean(SqsTemplate.class, () -> template)
				.withPropertyValues("DEV_SCRIPT_GENERATION_QUEUE=" + QUEUE_URL + "script-dev",
						"PROD_SCRIPT_GENERATION_QUEUE=" + QUEUE_URL + "script-prod")
				.run(context -> {
					assertThat(context).hasSingleBean(ScriptGenerationRequester.class)
							.hasSingleBean(SqsScriptGenerationRequester.class)
							.hasSingleBean(ScriptGenerationWorker.class);
					context.getBean(ScriptGenerationRequester.class).request(1L);
					verify(template).send(QUEUE_URL + queue, ScriptGenerationMessage.of(1L));

					var containers = context.getBean(MessageListenerContainerRegistry.class).getListenerContainers();
					assertThat(containers).hasSize(1);
					var container = (SqsMessageListenerContainer<?>) containers.iterator().next();
					assertThat(container.isRunning()).isTrue();
					assertThat(container.getQueueNames()).containsExactly(QUEUE_URL + queue);
					assertThat(container.getContainerOptions().getMaxConcurrentMessages()).isEqualTo(2);
					assertThat(container.getContainerOptions().getMaxMessagesPerPoll()).isEqualTo(2);
				});
	}

	@ParameterizedTest
	@CsvSource({"dev, DEV_SCRIPT_GENERATION_QUEUE", "prod, PROD_SCRIPT_GENERATION_QUEUE"})
	void 서버에서_대본_큐_설정이_누락되면_시작에_실패한다(String profile, String key) {
		withProfile(profile).withBean(SqsAsyncClient.class, () -> client).run(context -> {
			assertThat(context).hasFailed();
			assertThat(context.getStartupFailure()).hasStackTraceContaining(key);
		});
	}

	@Test
	void 대본_큐_설정이_비어_있으면_시작에_실패한다() {
		withWorker("").run(context -> {
			assertThat(context).hasFailed();
			assertThat(context.getStartupFailure()).hasStackTraceContaining("대본 생성 큐를 설정해 주세요.");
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
		// 모든 실패 사례를 수신한 뒤 정상 메시지의 삭제 요청을 확인한다.
		when(client.receiveMessage(any(ReceiveMessageRequest.class)))
				.thenReturn(batch(
						message("invalid", "{\"jobType\":\"SCRIPT_GENERATION\",\"scriptId\":null}"),
						message("missing", "{\"jobType\":\"SCRIPT_GENERATION\"}")))
				.thenReturn(batch(
						message("missing-type", "{\"scriptId\":3}"),
						message("wrong-type", "{\"jobType\":\"STORY_PRODUCTION\",\"scriptId\":4}")))
				.thenReturn(batch(
						message("malformed", "{"),
						message("failure", "{\"jobType\":\"SCRIPT_GENERATION\",\"scriptId\":2}")))
				.thenReturn(batch(message("success", "{\"jobType\":\"SCRIPT_GENERATION\",\"scriptId\":1}")))
				.thenAnswer(call -> emptyPoll());
		when(client.deleteMessageBatch(any(DeleteMessageBatchRequest.class)))
				.thenAnswer(call -> deleteSuccess(call.getArgument(0)));

		withWorker(QUEUE_URL + "test").run(context -> {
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

	@Test
	void 삭제에_실패한_메시지가_재전달되면_다시_처리하고_새_수신_핸들로_삭제한다() {
		AcknowledgementResultCallback<Object> callback = mock();
		Message original = message("first", "{\"jobType\":\"SCRIPT_GENERATION\",\"scriptId\":1}");
		var queue = new ConcurrentLinkedQueue<Message>();
		queue.add(original);
		when(client.receiveMessage(any(ReceiveMessageRequest.class))).thenAnswer(call -> {
			Message next = queue.poll();
			return next == null ? emptyPoll() : batch(next);
		});
		when(client.deleteMessageBatch(any(DeleteMessageBatchRequest.class)))
				.thenReturn(failedFuture(new IllegalStateException("메시지 삭제 실패")))
				.thenAnswer(call -> deleteSuccess(call.getArgument(0)));

		withWorker(QUEUE_URL + "test").withBean(AcknowledgementResultCallback.class, () -> callback)
				.run(context -> {
					await().untilAsserted(() -> verify(callback).onFailure(any(), any()));
					verify(callback, never()).onSuccess(any());
					verify(service).generate(1L);

					// SQS가 같은 메시지를 다시 전달할 때는 수신 핸들이 달라진다.
					queue.add(original.toBuilder().receiptHandle("second").build());
					await().untilAsserted(() -> verify(callback).onSuccess(any()));
				});

		verify(service, times(2)).generate(1L);
		ArgumentCaptor<DeleteMessageBatchRequest> deletion = ArgumentCaptor.forClass(DeleteMessageBatchRequest.class);
		verify(client, times(2)).deleteMessageBatch(deletion.capture());
		assertThat(deletion.getAllValues()).flatExtracting(DeleteMessageBatchRequest::entries)
				.extracting(entry -> entry.receiptHandle()).containsExactly("first", "second");
	}

	private CompletableFuture<DeleteMessageBatchResponse> deleteSuccess(DeleteMessageBatchRequest request) {
		return completedFuture(DeleteMessageBatchResponse.builder().successful(request.entries().stream()
				.map(entry -> DeleteMessageBatchResultEntry.builder().id(entry.id()).build()).toList()).build());
	}

	private ApplicationContextRunner withSqs() {
		return contextRunner.withPropertyValues("spring.cloud.aws.sqs.enabled=true")
				.withBean(SqsAsyncClient.class, () -> client);
	}

	private ApplicationContextRunner withWorker(String queue) {
		return withProfile("dev").withPropertyValues("DEV_SCRIPT_GENERATION_QUEUE=" + queue)
				.withBean(SqsAsyncClient.class, () -> client);
	}

	private ApplicationContextRunner withProfile(String profile) {
		return contextRunner.withPropertyValues("spring.profiles.active=" + profile)
				.withBean(ScriptGenerationService.class, () -> service)
				.withBean(LocalValidatorFactoryBean.class)
				.withUserConfiguration(InProcessScriptGenerationRequester.class, SqsScriptGenerationRequester.class,
						ScriptGenerationWorker.class);
	}

	private CompletableFuture<ReceiveMessageResponse> emptyPoll() {
		return CompletableFuture.supplyAsync(() -> ReceiveMessageResponse.builder().build(),
				CompletableFuture.delayedExecutor(100, TimeUnit.MILLISECONDS));
	}

	private CompletableFuture<ReceiveMessageResponse> batch(Message... messages) {
		return completedFuture(ReceiveMessageResponse.builder().messages(messages).build());
	}

	private Message message(String receiptHandle, String body) {
		return Message.builder().messageId(UUID.randomUUID().toString()).receiptHandle(receiptHandle).body(body).build();
	}
}
