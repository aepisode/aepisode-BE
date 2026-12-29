-- 애피소드 1차 MVP 기본 테이블 15개.
-- 로그인 세션, 리프레시 토큰, 소셜 인증 정보 테이블은 V2에서 추가한다.
-- 공유 DB에 한 번 적용된 뒤에는 이 파일을 고치지 않고 새 버전 파일을 추가한다.

-- ============ 앱 설정 ============

CREATE TABLE app_setting (
    setting_key VARCHAR(100) NOT NULL,
    enabled     BOOLEAN      NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_app_setting PRIMARY KEY (setting_key)
);

-- AI 긴급 중지 스위치. 끌 때는 이 행의 enabled를 false로 바꾼다.
INSERT INTO app_setting (setting_key, enabled, updated_at)
VALUES ('AI_GENERATION_ENABLED', TRUE, now());

-- ============ 보호자와 아이 ============

CREATE TABLE guardian (
    id          BIGINT       GENERATED ALWAYS AS IDENTITY,
    provider    VARCHAR(100) NOT NULL,
    subject     TEXT         NOT NULL,
    login_email TEXT,
    status      VARCHAR(100) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_guardian PRIMARY KEY (id),
    CONSTRAINT uk_guardian_provider_subject UNIQUE (provider, subject)
);

CREATE TABLE child (
    id          BIGINT       GENERATED ALWAYS AS IDENTITY,
    guardian_id BIGINT       NOT NULL,
    nickname    VARCHAR(10)  NOT NULL,
    birth_year  INTEGER      NOT NULL,
    birth_month INTEGER      NOT NULL,
    gender      VARCHAR(100) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_child PRIMARY KEY (id),
    -- 아이는 보호자당 1명만 등록한다.
    CONSTRAINT uk_child_guardian UNIQUE (guardian_id),
    CONSTRAINT fk_child_guardian FOREIGN KEY (guardian_id) REFERENCES guardian (id),
    CONSTRAINT ck_child_birth_month CHECK (birth_month BETWEEN 1 AND 12)
);

-- 동의를 바꿀 때마다 새 행을 쌓는다. 가장 최근 행이 지금 상태다.
CREATE TABLE consent_event (
    id             BIGINT       GENERATED ALWAYS AS IDENTITY,
    guardian_id    BIGINT       NOT NULL,
    purpose        VARCHAR(100) NOT NULL,
    policy_version VARCHAR(100) NOT NULL,
    decision       VARCHAR(100) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_consent_event PRIMARY KEY (id),
    CONSTRAINT fk_consent_event_guardian FOREIGN KEY (guardian_id) REFERENCES guardian (id)
);

CREATE TABLE guardian_notice (
    id                        BIGINT       GENERATED ALWAYS AS IDENTITY,
    guardian_id               BIGINT       NOT NULL,
    channel                   VARCHAR(100) NOT NULL,
    recipient_email           TEXT         NOT NULL,
    status                    VARCHAR(100) NOT NULL,
    legal_guardian_checked_at TIMESTAMPTZ  NOT NULL,
    sent_at                   TIMESTAMPTZ,
    replied_at                TIMESTAMPTZ,
    created_at                TIMESTAMPTZ  NOT NULL,
    updated_at                TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_guardian_notice PRIMARY KEY (id),
    CONSTRAINT fk_guardian_notice_guardian FOREIGN KEY (guardian_id) REFERENCES guardian (id)
);

-- ============ 대본 ============

CREATE TABLE script (
    id             BIGINT       GENERATED ALWAYS AS IDENTITY,
    guardian_id    BIGINT       NOT NULL,
    request_key    VARCHAR(100) NOT NULL,
    concern        TEXT         NOT NULL,
    title          TEXT,
    content        JSONB,
    status         VARCHAR(100) NOT NULL,
    failure_reason TEXT,
    is_edited      BOOLEAN      NOT NULL,
    rewrite_used   BOOLEAN      NOT NULL,
    completed_at   TIMESTAMPTZ,
    last_edited_at TIMESTAMPTZ,
    -- 완성하거나 마지막으로 고친 때부터 7일. 만드는 중에는 아직 값이 없을 수 있다.
    expires_at     TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_script PRIMARY KEY (id),
    CONSTRAINT uk_script_guardian_request_key UNIQUE (guardian_id, request_key),
    -- story의 복합 FK가 참조한다.
    CONSTRAINT uk_script_guardian_id UNIQUE (guardian_id, id),
    CONSTRAINT fk_script_guardian FOREIGN KEY (guardian_id) REFERENCES guardian (id),
    CONSTRAINT ck_script_completed_at CHECK (completed_at >= created_at),
    -- 완성된 대본만 고칠 수 있다.
    CONSTRAINT ck_script_last_edited_at CHECK (
        last_edited_at IS NULL OR (completed_at IS NOT NULL AND last_edited_at >= completed_at)
    ),
    -- 계산은 서버 코드가 하고, DB는 완성된 대본의 만료일이 비거나 틀리면 막는다.
    -- 만들다 실패한 대본도 남은 고민을 지울 날짜를 적을 수 있도록 완성 전에는 검사하지 않는다.
    CONSTRAINT ck_script_expires_at CHECK (
        completed_at IS NULL
        OR (expires_at IS NOT NULL
            AND expires_at = COALESCE(last_edited_at, completed_at) + INTERVAL '168 hours')
    )
);

-- 한 사람이 대본을 동시에 1개만 만들 수 있다. 이유는 아래 uq_active_story와 같다.
CREATE UNIQUE INDEX uq_generating_script ON script (guardian_id)
    WHERE status = 'GENERATING';

-- 대본이 지워져도 하루 횟수는 남아야 해서 script와 따로 센다.
CREATE TABLE script_daily_usage (
    id               BIGINT      GENERATED ALWAYS AS IDENTITY,
    guardian_id      BIGINT      NOT NULL,
    usage_date       DATE        NOT NULL,
    generation_count INTEGER     NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_script_daily_usage PRIMARY KEY (id),
    CONSTRAINT uk_script_daily_usage_guardian_date UNIQUE (guardian_id, usage_date),
    CONSTRAINT fk_script_daily_usage_guardian FOREIGN KEY (guardian_id) REFERENCES guardian (id),
    CONSTRAINT ck_script_daily_usage_count CHECK (generation_count >= 0)
);

-- ============ 동화 ============

CREATE TABLE story (
    id           BIGINT       GENERATED ALWAYS AS IDENTITY,
    owner_id     BIGINT,
    script_id    BIGINT,
    kind         VARCHAR(100) NOT NULL,
    status       VARCHAR(100) NOT NULL,
    title        TEXT         NOT NULL,
    topic        TEXT         NOT NULL,
    button_text  TEXT         NOT NULL,
    cover_key    TEXT,
    published_at TIMESTAMPTZ,
    hidden_at    TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_story PRIMARY KEY (id),
    CONSTRAINT uk_story_script UNIQUE (script_id),
    CONSTRAINT fk_story_owner FOREIGN KEY (owner_id) REFERENCES guardian (id),
    -- 다른 보호자의 대본을 연결할 수 없다. 대본을 지우면 script_id만 비우고 주인은 남긴다.
    -- 컬럼 이름을 빼면 owner_id까지 비워져서 동화의 주인이 사라진다.
    CONSTRAINT fk_story_script FOREIGN KEY (owner_id, script_id)
        REFERENCES script (guardian_id, id) ON DELETE SET NULL (script_id),
    -- 개인 동화는 주인이 있고, 추천 동화는 주인과 대본이 없다.
    CONSTRAINT ck_story_kind_owner CHECK (
        (kind = 'PERSONAL' AND owner_id IS NOT NULL)
        OR (kind = 'RECOMMENDED' AND owner_id IS NULL AND script_id IS NULL)
    )
);

-- 한 사람이 동시에 1편만 만들 수 있다. 서버가 먼저 확인해도 동시 요청은 함께 통과할 수 있어 DB에서 막는다.
CREATE UNIQUE INDEX uq_active_story ON story (owner_id)
    WHERE status IN ('CHECKING', 'PENDING', 'PROCESSING');

CREATE TABLE story_option (
    id             BIGINT      GENERATED ALWAYS AS IDENTITY,
    story_id       BIGINT      NOT NULL,
    option_no      INTEGER     NOT NULL,
    action_text    TEXT        NOT NULL,
    is_desirable   BOOLEAN     NOT NULL,
    image_key      TEXT,
    guide_question TEXT,
    guide_activity TEXT,
    created_at     TIMESTAMPTZ NOT NULL,
    updated_at     TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_story_option PRIMARY KEY (id),
    CONSTRAINT uk_story_option_no UNIQUE (story_id, option_no),
    -- scene과 viewing의 복합 FK가 참조한다.
    CONSTRAINT uk_story_option_story_id UNIQUE (story_id, id),
    CONSTRAINT fk_story_option_story FOREIGN KEY (story_id) REFERENCES story (id),
    CONSTRAINT ck_story_option_no CHECK (option_no IN (1, 2))
);

CREATE TABLE scene (
    id          BIGINT      GENERATED ALWAYS AS IDENTITY,
    story_id    BIGINT      NOT NULL,
    option_id   BIGINT,
    sequence_no INTEGER     NOT NULL,
    narration   TEXT        NOT NULL,
    image_key   TEXT,
    audio_key   TEXT,
    -- 음성 길이. 음성을 만든 뒤에 알 수 있다.
    duration_ms INTEGER,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_scene PRIMARY KEY (id),
    CONSTRAINT uk_scene_sequence UNIQUE (story_id, sequence_no),
    CONSTRAINT fk_scene_story FOREIGN KEY (story_id) REFERENCES story (id),
    -- 다른 동화의 선택지를 연결할 수 없다.
    CONSTRAINT fk_scene_story_option FOREIGN KEY (story_id, option_id)
        REFERENCES story_option (story_id, id),
    -- 1~5는 공통 장면, 6~9는 결말 장면이다.
    -- A 결말 6~7, B 결말 8~9 규칙은 story_option을 봐야 알 수 있어 서버 코드에서 확인한다.
    CONSTRAINT ck_scene_sequence_option CHECK (
        (sequence_no BETWEEN 1 AND 5 AND option_id IS NULL)
        OR (sequence_no BETWEEN 6 AND 9 AND option_id IS NOT NULL)
    ),
    CONSTRAINT ck_scene_duration CHECK (duration_ms > 0)
);

CREATE TABLE scene_sentence (
    id          BIGINT      GENERATED ALWAYS AS IDENTITY,
    scene_id    BIGINT      NOT NULL,
    sentence_no INTEGER     NOT NULL,
    speaker     TEXT        NOT NULL,
    subtitle    TEXT        NOT NULL,
    -- 자막 시간은 음성을 만든 뒤에 알 수 있다.
    start_ms    INTEGER,
    end_ms      INTEGER,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_scene_sentence PRIMARY KEY (id),
    CONSTRAINT uk_scene_sentence_no UNIQUE (scene_id, sentence_no),
    CONSTRAINT fk_scene_sentence_scene FOREIGN KEY (scene_id) REFERENCES scene (id),
    CONSTRAINT ck_scene_sentence_no CHECK (sentence_no >= 1),
    -- CHECK는 결과가 NULL이면 통과하므로, 한쪽만 채운 경우를 막으려면 IS NOT NULL을 함께 적어야 한다.
    CONSTRAINT ck_scene_sentence_time CHECK (
        (start_ms IS NULL AND end_ms IS NULL)
        OR (start_ms IS NOT NULL AND end_ms IS NOT NULL AND start_ms >= 0 AND start_ms < end_ms)
    )
);

-- ============ 제작 ============

CREATE TABLE production (
    id           BIGINT       GENERATED ALWAYS AS IDENTITY,
    story_id     BIGINT       NOT NULL,
    request_key  VARCHAR(100) NOT NULL,
    status       VARCHAR(100) NOT NULL,
    failure_code VARCHAR(100),
    finished_at  TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_production PRIMARY KEY (id),
    CONSTRAINT uk_production_request_key UNIQUE (request_key),
    CONSTRAINT fk_production_story FOREIGN KEY (story_id) REFERENCES story (id),
    CONSTRAINT ck_production_finished_at CHECK (finished_at >= created_at)
);

-- 그림 1장, 음성 1개마다 한 행. 실패한 항목만 다시 시도하려고 횟수를 따로 센다.
CREATE TABLE production_item (
    id            BIGINT       GENERATED ALWAYS AS IDENTITY,
    production_id BIGINT       NOT NULL,
    scene_id      BIGINT       NOT NULL,
    asset_type    VARCHAR(100) NOT NULL,
    status        VARCHAR(100) NOT NULL,
    attempt_count INTEGER      NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_production_item PRIMARY KEY (id),
    CONSTRAINT uk_production_item_asset UNIQUE (production_id, scene_id, asset_type),
    CONSTRAINT fk_production_item_production FOREIGN KEY (production_id) REFERENCES production (id),
    CONSTRAINT fk_production_item_scene FOREIGN KEY (scene_id) REFERENCES scene (id),
    CONSTRAINT ck_production_item_asset_type CHECK (asset_type IN ('IMAGE', 'AUDIO')),
    -- 처음 1번과 재시도 2번.
    CONSTRAINT ck_production_item_attempt CHECK (attempt_count BETWEEN 0 AND 3)
);

-- ============ 감상 기록 ============

CREATE TABLE viewing (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY,
    child_id        BIGINT       NOT NULL,
    story_id        BIGINT       NOT NULL,
    first_option_id BIGINT       NOT NULL,
    request_key     VARCHAR(100) NOT NULL,
    chosen_at       TIMESTAMPTZ  NOT NULL,
    completed_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_viewing PRIMARY KEY (id),
    CONSTRAINT uk_viewing_child_request_key UNIQUE (child_id, request_key),
    CONSTRAINT fk_viewing_child FOREIGN KEY (child_id) REFERENCES child (id),
    CONSTRAINT fk_viewing_story FOREIGN KEY (story_id) REFERENCES story (id),
    CONSTRAINT fk_viewing_story_option FOREIGN KEY (story_id, first_option_id)
        REFERENCES story_option (story_id, id),
    CONSTRAINT ck_viewing_completed_at CHECK (completed_at >= created_at AND completed_at >= chosen_at)
);

-- ============ 별 ============

CREATE TABLE star_entry (
    id            BIGINT       GENERATED ALWAYS AS IDENTITY,
    guardian_id   BIGINT       NOT NULL,
    production_id BIGINT,
    entry_type    VARCHAR(100) NOT NULL,
    delta         INTEGER      NOT NULL,
    business_date DATE         NOT NULL,
    event_key     VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_star_entry PRIMARY KEY (id),
    CONSTRAINT uk_star_entry_event_key UNIQUE (event_key),
    -- 제작 1건에 차감과 환급은 한 번씩만. 지급과 소멸은 production_id가 NULL이라 걸리지 않는다.
    CONSTRAINT uk_star_entry_production_type UNIQUE (production_id, entry_type),
    CONSTRAINT fk_star_entry_guardian FOREIGN KEY (guardian_id) REFERENCES guardian (id),
    CONSTRAINT fk_star_entry_production FOREIGN KEY (production_id) REFERENCES production (id),
    CONSTRAINT ck_star_entry_delta CHECK (delta <> 0 AND (entry_type <> 'EXPIRY' OR delta < 0))
);

-- ============ 조회용 인덱스 ============

CREATE INDEX idx_story_owner_created ON story (owner_id, created_at DESC);
CREATE INDEX idx_story_kind_published ON story (kind, published_at DESC);
CREATE INDEX idx_viewing_child_created ON viewing (child_id, created_at DESC);
CREATE INDEX idx_viewing_child_story_created ON viewing (child_id, story_id, created_at DESC);
CREATE INDEX idx_star_entry_guardian_created ON star_entry (guardian_id, created_at DESC);
CREATE INDEX idx_production_story ON production (story_id);
CREATE INDEX idx_production_item_scene ON production_item (scene_id);
CREATE INDEX idx_consent_event_guardian_purpose ON consent_event (guardian_id, purpose, created_at DESC);
CREATE INDEX idx_script_expires_at ON script (expires_at);
