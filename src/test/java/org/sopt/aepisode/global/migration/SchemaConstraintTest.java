package org.sopt.aepisode.global.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.util.Base64;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SchemaConstraintTest {

	@Autowired
	private JdbcTemplate jdbc;

	@DynamicPropertySource
	static void registerJwtSecret(DynamicPropertyRegistry registry) {
		byte[] key = new byte[32];
		new SecureRandom().nextBytes(key);
		String secret = Base64.getEncoder().encodeToString(key);
		registry.add("jwt.secret", () -> secret);
	}

	@Test
	void 마이그레이션을_적용하면_AI가_켜진_상태로_시작한다() {
		assertThat(jdbc.queryForObject(
			"SELECT enabled FROM app_setting WHERE setting_key = 'AI_GENERATION_ENABLED'", Boolean.class)).isTrue();
	}

	@Test
	void 보호자가_아이를_두_명_등록하면_저장할_수_없다() {
		long guardianId = insertGuardian("a");
		insertChild(guardianId);

		assertViolates("uk_child_guardian", () -> insertChild(guardianId));
	}

	@ParameterizedTest
	@ValueSource(strings = {"CHECKING", "PENDING", "PROCESSING"})
	void 만드는_중인_동화가_있으면_새_동화를_만들_수_없다(String status) {
		long guardianId = insertGuardian("a");
		insertStory(guardianId, null, status);

		assertViolates("uq_active_story", () -> insertStory(guardianId, null, "PROCESSING"));
	}

	@Test
	void 끝난_동화만_있거나_보호자가_다르면_새_동화를_만들_수_있다() {
		long guardianId = insertGuardian("a");
		long otherGuardianId = insertGuardian("b");
		insertStory(guardianId, null, "COMPLETED");
		insertStory(guardianId, null, "FAILED");
		insertStory(otherGuardianId, null, "PROCESSING");

		assertThatCode(() -> insertStory(guardianId, null, "PROCESSING")).doesNotThrowAnyException();
	}

	@Test
	void 만드는_중인_대본이_있으면_새_대본을_만들_수_없다() {
		long guardianId = insertGuardian("a");
		insertScript(guardianId, "key-1", "GENERATING");

		assertViolates("uq_generating_script", () -> insertScript(guardianId, "key-2", "GENERATING"));
	}

	@Test
	void 완성된_대본만_있거나_보호자가_다르면_새_대본을_만들_수_있다() {
		long guardianId = insertGuardian("a");
		insertScript(guardianId, "key-1", "READY");
		insertScript(guardianId, "key-2", "FAILED");
		insertScript(insertGuardian("b"), "key-1", "GENERATING");

		assertThatCode(() -> insertScript(guardianId, "key-3", "GENERATING")).doesNotThrowAnyException();
	}

	@Test
	void 대본을_완성한_뒤_고친_시각은_저장할_수_있다() {
		long scriptId = insertScript(insertGuardian("a"), "key", "READY");

		assertThatCode(() -> updateScriptTimes(scriptId, 1, 2)).doesNotThrowAnyException();
	}

	@Test
	void 대본_완성_시각이_생성보다_빠르면_저장할_수_없다() {
		long scriptId = insertScript(insertGuardian("a"), "key", "READY");

		assertViolates("ck_script_completed_at", () -> updateScriptTimes(scriptId, -1, null));
	}

	@ParameterizedTest
	@CsvSource({"2,1", ",1"})
	void 대본을_완성하기_전에_고친_시각은_저장할_수_없다(Integer completedAfter, Integer editedAfter) {
		long scriptId = insertScript(insertGuardian("a"), "key", "READY");

		assertViolates("ck_script_last_edited_at", () -> updateScriptTimes(scriptId, completedAfter, editedAfter));
	}

	@ParameterizedTest
	@CsvSource(value = {"NULL", "completed_at + INTERVAL '6 days'", "completed_at + INTERVAL '7 days'"})
	void 완성된_대본의_만료일이_비었거나_마지막_수정에서_7일_뒤가_아니면_저장할_수_없다(String expiresAt) {
		long scriptId = insertScript(insertGuardian("a"), "key", "READY");
		updateScriptTimes(scriptId, 1, 2);

		assertViolates("ck_script_expires_at",
			() -> jdbc.update("UPDATE script SET expires_at = " + expiresAt + " WHERE id = ?", scriptId));
	}

	@Test
	void 대본을_고치고_만료일을_늘리지_않으면_저장할_수_없다() {
		long scriptId = insertScript(insertGuardian("a"), "key", "READY");
		updateScriptTimes(scriptId, 1, null);

		assertViolates("ck_script_expires_at", () -> jdbc.update(
			"UPDATE script SET last_edited_at = completed_at + INTERVAL '1 day' WHERE id = ?", scriptId));
	}

	@Test
	void 만들다_실패한_대본에도_만료일을_저장할_수_있다() {
		long scriptId = insertScript(insertGuardian("a"), "key", "FAILED");

		assertThatCode(() -> jdbc.update(
			"UPDATE script SET expires_at = created_at + INTERVAL '7 days' WHERE id = ?", scriptId))
			.doesNotThrowAnyException();
	}

	@Test
	void 대본을_지우면_동화의_대본_연결만_비워지고_주인은_남는다() {
		long guardianId = insertGuardian("a");
		long scriptId = insertScript(guardianId, "key", "READY");
		long storyId = insertStory(guardianId, scriptId, "COMPLETED");

		jdbc.update("DELETE FROM script WHERE id = ?", scriptId);

		assertThat(jdbc.queryForMap("SELECT owner_id, script_id FROM story WHERE id = ?", storyId))
			.containsEntry("owner_id", guardianId)
			.containsEntry("script_id", null);
	}

	@Test
	void 다른_보호자의_대본은_동화에_연결할_수_없다() {
		long guardianId = insertGuardian("a");
		long otherScriptId = insertScript(insertGuardian("b"), "key", "READY");

		assertViolates("fk_story_script", () -> insertStory(guardianId, otherScriptId, "COMPLETED"));
	}

	@Test
	void 다른_동화의_선택지는_장면에_연결할_수_없다() {
		long guardianId = insertGuardian("a");
		long storyId = insertStory(guardianId, null, "COMPLETED");
		long otherOptionId = insertOption(insertStory(guardianId, null, "COMPLETED"), 1);

		assertViolates("fk_scene_story_option", () -> insertScene(storyId, otherOptionId, 6));
	}

	@Test
	void 공통_장면에_선택지가_있으면_저장할_수_없다() {
		long storyId = insertStory(insertGuardian("a"), null, "COMPLETED");
		long optionId = insertOption(storyId, 1);
		insertScene(storyId, null, 5);
		insertScene(storyId, optionId, 6);

		assertViolates("ck_scene_sequence_option", () -> insertScene(storyId, optionId, 4));
	}

	@Test
	void 결말_장면에_선택지가_없으면_저장할_수_없다() {
		long storyId = insertStory(insertGuardian("a"), null, "COMPLETED");

		assertViolates("ck_scene_sequence_option", () -> insertScene(storyId, null, 6));
	}

	@ParameterizedTest
	@ValueSource(ints = {0, -1})
	void 음성_길이가_0_이하이면_저장할_수_없다(int durationMs) {
		long sceneId = insertScene(insertStory(insertGuardian("a"), null, "PROCESSING"), null, 1);

		assertViolates("ck_scene_duration",
			() -> jdbc.update("UPDATE scene SET duration_ms = ? WHERE id = ?", durationMs, sceneId));
	}

	@Test
	void 자막_시간은_음성을_만들기_전에는_비워_둘_수_있다() {
		long sceneId = insertScene(insertStory(insertGuardian("a"), null, "PROCESSING"), null, 1);

		assertThatCode(() -> {
			insertSentence(sceneId, 1, null, null);
			insertSentence(sceneId, 2, 0, 3200);
		}).doesNotThrowAnyException();
	}

	@ParameterizedTest
	@CsvSource({"0,", ",3200", "3200,3200", "-1,100"})
	void 자막_시간이_한쪽만_있거나_순서가_틀리면_저장할_수_없다(Integer startMs, Integer endMs) {
		long sceneId = insertScene(insertStory(insertGuardian("a"), null, "PROCESSING"), null, 1);

		assertViolates("ck_scene_sentence_time", () -> insertSentence(sceneId, 1, startMs, endMs));
	}

	@Test
	void 같은_제작의_별을_두_번_환급할_수_없다() {
		long guardianId = insertGuardian("a");
		long productionId = insertProduction(insertStory(guardianId, null, "FAILED"));
		insertStar(guardianId, productionId, "USE", -1, "use-1");
		insertStar(guardianId, productionId, "REFUND", 1, "refund-1");

		assertViolates("uk_star_entry_production_type",
			() -> insertStar(guardianId, productionId, "REFUND", 1, "refund-2"));
	}

	private void assertViolates(String constraintName, ThrowingCallable action) {
		assertThatThrownBy(action)
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining(constraintName);
	}

	private long insertGuardian(String subject) {
		return insert("""
			INSERT INTO guardian (provider, subject, status, created_at, updated_at)
			VALUES ('GOOGLE', ?, 'ACTIVE', now(), now()) RETURNING id""", subject);
	}

	private long insertChild(long guardianId) {
		return insert("""
			INSERT INTO child (guardian_id, nickname, birth_year, birth_month, gender, created_at, updated_at)
			VALUES (?, '테스트', 2021, 5, 'MALE', now(), now()) RETURNING id""", guardianId);
	}

	private long insertScript(long guardianId, String requestKey, String status) {
		return insert("""
			INSERT INTO script (guardian_id, request_key, concern, status, is_edited, rewrite_used, created_at, updated_at)
			VALUES (?, ?, '테스트 고민', ?, FALSE, FALSE, now(), now()) RETURNING id""", guardianId, requestKey, status);
	}

	private void updateScriptTimes(long scriptId, Integer completedAfterMinutes, Integer editedAfterMinutes) {
		jdbc.update("""
			UPDATE script SET completed_at = created_at + make_interval(mins => ?),
				last_edited_at = created_at + make_interval(mins => ?),
				expires_at = created_at + make_interval(mins => ?) + INTERVAL '7 days' WHERE id = ?""",
			completedAfterMinutes, editedAfterMinutes,
			editedAfterMinutes != null ? editedAfterMinutes : completedAfterMinutes, scriptId);
	}

	private long insertStory(long ownerId, Long scriptId, String status) {
		return insert("""
			INSERT INTO story (owner_id, script_id, kind, status, title, topic, button_text, created_at, updated_at)
			VALUES (?, ?, 'PERSONAL', ?, '제목', '주제', '버튼', now(), now()) RETURNING id""", ownerId, scriptId, status);
	}

	private long insertOption(long storyId, int optionNo) {
		return insert("""
			INSERT INTO story_option (story_id, option_no, action_text, is_desirable, created_at, updated_at)
			VALUES (?, ?, '행동', TRUE, now(), now()) RETURNING id""", storyId, optionNo);
	}

	private long insertScene(long storyId, Long optionId, int sequenceNo) {
		return insert("""
			INSERT INTO scene (story_id, option_id, sequence_no, narration, created_at, updated_at)
			VALUES (?, ?, ?, '본문', now(), now()) RETURNING id""", storyId, optionId, sequenceNo);
	}

	private long insertSentence(long sceneId, int sentenceNo, Integer startMs, Integer endMs) {
		return insert("""
			INSERT INTO scene_sentence (scene_id, sentence_no, speaker, subtitle, start_ms, end_ms, created_at, updated_at)
			VALUES (?, ?, '내레이터', '자막', ?, ?, now(), now()) RETURNING id""", sceneId, sentenceNo, startMs, endMs);
	}

	private long insertProduction(long storyId) {
		return insert("""
			INSERT INTO production (story_id, request_key, status, created_at, updated_at)
			VALUES (?, 'key', 'FAILED', now(), now()) RETURNING id""", storyId);
	}

	private long insertStar(long guardianId, long productionId, String entryType, int delta, String eventKey) {
		return insert("""
			INSERT INTO star_entry (guardian_id, production_id, entry_type, delta, business_date, event_key, created_at)
			VALUES (?, ?, ?, ?, CURRENT_DATE, ?, now()) RETURNING id""",
			guardianId, productionId, entryType, delta, eventKey);
	}

	private long insert(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}
}
