-- 새 대본이 완성되면 이전 대본은 지워진다. 제작 중에도 그림 설명과 인물 모습을 쓸 수 있도록 접수할 때 복사해 둔다.
ALTER TABLE production ADD COLUMN script_content JSONB;
-- 같은 요청 키로 다른 대본을 보냈는지 비교한다. 대본이 지워진 뒤에도 비교해야 해서 FK를 걸지 않는다.
ALTER TABLE production ADD COLUMN script_id BIGINT;

-- 대본 AI가 아직 주제와 버튼 문구를 쓰지 않는다. 임시 문구를 넣는 대신 비워 둔다.
ALTER TABLE story ALTER COLUMN topic DROP NOT NULL;
ALTER TABLE story ALTER COLUMN button_text DROP NOT NULL;
