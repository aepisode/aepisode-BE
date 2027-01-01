-- 대본 만들기를 실제로 시작한 시각. 접수만 된 대본은 비어 있다.
-- 접수하면 바로 GENERATING이라, 이 값이 없으면 같은 작업이 두 번 와도 이미 시작했는지 구분할 수 없다.
ALTER TABLE script ADD COLUMN started_at TIMESTAMPTZ;
