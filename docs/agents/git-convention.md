# Git 협업 규칙

### Branch Strategy

Git Flow 기반의 브랜치 전략을 사용한다.

| Branch | Purpose |
| --- | --- |
| `main` | 배포 브랜치 |
| `develop` | 개발 통합 브랜치 |
| `{type}/#{issue-number}` | 개별 작업 브랜치 |

- 작업 시작 전 관련 Issue를 확인하고, 존재하지 않는 경우 사용자에게 Issue 생성을 제안한다.
- 최신 develop 브랜치를 기준으로 작업 브랜치를 생성한다.
- 작업 브랜치는 PR을 통해 develop 브랜치에 병합한다.
- 릴리즈 시점에 develop 브랜치를 main 브랜치에 병합한다.
- main 및 develop 브랜치에 직접 Push하지 않는다.

#### Branch Examples

```text
feat/#1
fix/#2
chore/#3
docs/#12
```

### Commit Convention

커밋 메시지는 다음 형식을 따른다.

```text
{type}: {작업 내용} (#{이슈번호})
```

| Type | Description |
| --- | --- |
| `feat` | 새로운 기능 추가 |
| `fix` | 버그 수정 |
| `docs` | 문서 작성 및 수정 |
| `style` | 코드 동작에 영향을 주지 않는 포맷 수정 |
| `refactor` | 코드 리팩토링 |
| `test` | 테스트 코드 추가 및 수정 |
| `chore` | 의존성, 설정 파일 등 기타 수정 |
| `design` | UI 디자인 변경 |
| `comment` | 주석 추가 및 변경 |
| `rename` | 파일 및 폴더 이름 변경 또는 이동 |
| `remove` | 파일 삭제 |
| `BREAKING CHANGE` | 호환성에 영향을 주는 주요 API 변경 |
| `HOTFIX` | 치명적인 버그의 긴급 수정 |

#### Commit Rules

- 커밋 유형을 제외한 제목과 본문은 한글로 작성한다.
- 제목은 영문 기준 50자 이내로 작성한다.
- 제목의 첫 글자가 영문인 경우 대문자로 작성한다.
- 제목 끝에 마침표를 붙이지 않는다.
- 제목 마지막에 관련 이슈 번호를 추가한다.
- 제목과 본문은 빈 줄로 구분한다.
- 본문에는 무엇을 변경했고 왜 변경했는지 작성한다.
- 여러 항목이 있는 경우 글머리 기호를 활용한다.
- 하나의 커밋에는 한 가지 변경 목적만 포함한다.

#### Commit Examples

```text
feat: 로그인 기능 구현 (#1)
fix: 동화 중복 생성 오류 수정 (#2)
refactor: 생성 상태 검증 로직 분리 (#3)
docs: AI 개발 지침 문서 작성 (#12)
test: 동화 생성 테스트 추가 (#5)
chore: Spring AI 의존성 추가 (#6)
```

### Issue & Pull Request Convention

Issue 및 PR 제목은 다음 형식을 따르며 타입은 대문자로 작성한다.

```text
[TYPE] 작업 내용
```

#### Examples

```text
[FEAT] 로그인 기능 구현
[FIX] 동화 중복 생성 오류 수정
[DOCS] AI 개발 지침 문서 작성
```

- Issue 작성 시 `.github/ISSUE_TEMPLATE/`의 기존 템플릿을 사용한다.
- PR 작성 시 `.github/pull_request_template.md`를 사용한다.
- 하나의 PR은 명확한 작업 목적과 범위를 갖도록 한다.
- 관련 이슈는 PR 본문에 `close #이슈번호` 형식으로 연결한다.
- 작업 내용과 변경 이유를 구체적으로 작성한다.
- 집중적으로 검토가 필요한 사항은 리뷰 요구사항에 명시한다.
- API, DB 및 공통 모듈 변경 시 영향 범위를 명시한다.
- 실제 수행한 테스트 및 검증 결과를 명시한다.
- Reviewers, Assignees, Labels 설정 여부를 확인한다.

### Code Review & Merge

- 리뷰어는 1명을 지정하며 돌아가면서 담당한다.
- 코드 리뷰는 요청 후 최대 2일 이내에 진행한다.
- CodeRabbit 리뷰를 확인하고 필요한 수정 사항을 반영한다.
- 필수 승인 수는 없으며 PR 작성자가 직접 Merge한다.
- Merge 완료 후 작업 브랜치를 즉시 삭제한다.
- 사용자의 명시적인 승인 없이 AI가 직접 Merge하거나 브랜치를 삭제하지 않는다.
