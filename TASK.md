# GitHub Issue #395 Task Contract

> Generated at: `2026-12-04T03:03:10+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `정확 좌표 시간 기준 파기 sweep`
- GitHub Issue: `#395`
- Branch: `feat/gh-395-coordinate-purge-sweep`
- Base branch: `main`

## Objective

- 위치기반서비스 운영 배포 전 점검표의 작업 C6. 신고서 관리지침 4.4의 파기 정책을 구현한다.
  - 위치 갱신 좌표(`active_user_presence`)는 만료(`expires_at`, 관측 시각 + 24h) 후 주기 작업으로 행을 삭제한다.
  - 글 발송 원점(`post_audience.origin_position_ciphertext`)은 질문글 만료(`direction_post.expires_at`, 제출 + 12h) 후 주기 작업으로 NULL로 바꾼다.
- 확인된 사실(2026-12-04, `origin/main` `6cf8297b`):
  - presence TTL `PT24H`은 조회 제외 조건일 뿐이다. 삭제 경로는 동의 철회와 탈퇴 요청의 `DELETE ... WHERE user_id`뿐이다.
  - 원점 암호문은 어디서도 지우지 않는다. V37이 `ck_post_audience_origin`을 제거했고 `PostAudience.restore`는 원점 NULL을 허용한다.
  - 매칭은 `canMatchAt`(만료 전)을 원점 조회보다 먼저 확인한다. 멱등 재생은 audience 메타데이터만, 답변·수신함 거리는 `post_recipient.distance_m`만 쓴다. 따라서 만료 후 원점 파기가 이 경로에 영향을 주지 않는다.
  - `qello.worker.scheduling.enabled` 기본값은 `false`다. 기존 `active_user_presence_expiry_idx`는 `receive_allowed = TRUE` 부분 인덱스다.
  - 최신 migration은 `V37__encrypt_exact_coordinates.sql`이다.
- 결정(2026-12-04, 사용자 승인): Issue #395 초안과 추천 결정을 승인했다.
  - sweep fixed-delay `PT1M`, batch 500, 실행당 최대 20 batch, `FOR UPDATE SKIP LOCKED`.
  - local·test가 아닌 프로필에서 위치 수집 게이트가 켜져 있으면 전역 scheduling과 coordinate-purge-sweep이 모두 켜져 있어야 기동한다.
  - dev에서도 파기 sweep을 켠다.
  - 만료 presence 행 삭제로 발송·미리보기 오류가 `DIR-APP-003` 대신 `DIR-APP-004`(둘 다 409)가 되는 것을 받아들인다.

## Scope

- 파기 전용 repository·SQL과 `CoordinatePurgeSweepWorker`.
- `CoordinatePurgeSweepScheduledAdapter`, `CoordinatePurgeSweepProperties`, `WorkerMetrics` 항목.
- 위치 수집 환경의 파기 sweep 필수 기동 가드.
- `V38__add_coordinate_purge_indexes.sql`: presence `expires_at` 전체 인덱스, `post_audience(post_id) WHERE origin_position_ciphertext IS NOT NULL` 부분 인덱스.
- `application.yml`, `application-dev.yml` 설정.
- `docs/location-collection-gate.md`, ERD·dbml·schema-manifest 반영.
- 승인된 테스트 계획에 따른 단위·통합 테스트와 최대 잔존 시간 측정·보고.

## Explicit exclusions

- `post_recipient` 거리·방위 파생값 보호(ADR-0009 D9).
- 운영자 접근 기록 파기, 백업 파기.
- 글 삭제 시 즉시 원점 파기.
- 운영 환경 설정 반영(Terraform, SSM).
- 테스트 계획 승인 전 production 코드와 migration 변경.
- HTTPS, 운영자 OTP(#377), 서버 백신 영역(다른 세션 담당).
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| `TASK.md`, 범위 | 사용자 | 사람의 범위 승인 |
| 테스트 계획 | 계획 에이전트 | 사람의 계획 승인 |
| sweep·migration·설정·테스트 | 실행 에이전트 | PR에서 작성자가 아닌 백엔드 한 명 승인 |

## Implementation file ownership

Java 경로 접두사는 `src/main/java/com/dnd/qello/`다. 테스트 파일은 승인된 테스트 계획의 소유 범위를 따른다.

| 구분 | 파일 | 용도 |
| --- | --- | --- |
| 신규 | `direction/repository/CoordinatePurgeRepository.java`, `direction/repository/jdbc/JdbcCoordinatePurgeRepository.java`, `direction/repository/jdbc/sql/CoordinatePurgeSql.java` | 만료 좌표 batch 삭제·NULL 처리 |
| 신규 | `direction/sweep/CoordinatePurgeSweepWorker.java` | batch 반복과 결과 집계 |
| 신규 | `direction/gate/CoordinatePurgeRequirement.java` | 위치 수집 환경 기동 가드 |
| 신규 | `scheduling/adapter/CoordinatePurgeSweepScheduledAdapter.java` | 주기 실행 |
| 신규 | `scheduling/config/CoordinatePurgeSweepProperties.java` | sweep 설정 |
| 수정 | `scheduling/observability/WorkerMetrics.java` | 지표 항목 |
| 신규 | `src/main/resources/db/migration/V38__add_coordinate_purge_indexes.sql` | 파기 조회 인덱스 |
| 수정 | `src/main/resources/application.yml`, `application-dev.yml` | sweep 설정 |
| 수정 | `docs/location-collection-gate.md`, `docs/product/data-model/DIRECTION_COMMUNICATION_ERD.md`, `direction_communication.dbml`, `schema-manifest.md` | 파기 기준·인덱스 문서 |
| 신규 | `docs/test-plans/gh-395-*.md`, `docs/reports/tests/gh-395-*.md` | 테스트 계획·보고 |

구현 중 변경(2026-12-04): sweep 설정은 `WorkerSchedulingProperties`에 필드를 더하지 않고 같은 prefix 아래 별도 record로 분리했다. 기존 record를 직접 생성하는 테스트 3개를 바꾸지 않기 위해서다. `WorkerSchedulingProperties.java`는 수정하지 않는다.

V38 추가로 최신 버전 기대가 바뀌는 기존 테스트(`FlywayMigrationContractTest`, `NotificationPreferenceMigrationIntegrationTest`, `CoordinateMigrationIntegrationTest`)는 테스트 계획에서 허용 범위를 정한다.

허용하지 않는다. 필요하면 멈추고 보고한다.

- `direction/matching/**`, `direction/service/**`, `direction/web/**`, `direction/consent/**`의 동작 변경.
- `ActiveUserPresenceRepository`, `PostAudienceRepository`의 시그니처 변경.
- `config/java-conventions/baseline.json`, `.github/workflows/**`, 다른 도메인 코드.

## Existing user-owned changes

- 작업 시작 시 `git status --short` 출력은 비어 있었고, task-init 후 `TASK.md` 하나다.
- `gh`와 `harness`는 `SSL_CERT_FILE`, `SSL_CERT_DIR`을 해제해 시스템 CA를 사용한다.
- 같은 시점에 다른 세션이 migration을 추가하면 V38 번호가 겹칠 수 있다. 나중에 병합되는 쪽이 rebase할 때 번호를 올린다.

## Validation

```bash
./harness check
./gradlew test
./gradlew integrationTest
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- 만료된 presence 행과 만료된 글의 원점 암호문이 sweep으로 물리 삭제된다(통합 테스트).
- 만료 전 행은 남고, 수신을 끈 사용자의 만료 행도 지워진다(통합 테스트).
- 원점을 지운 뒤에도 같은 멱등키 재요청이 기존 결과를 재생하고 거리 표시가 바뀌지 않는다(통합 테스트).
- 기동 가드가 파기 sweep이 꺼진 위치 수집 환경을 거부한다(테스트).
- 최종 보고에 sweep 주기를 포함한 최대 잔존 시간을 기록한다.
- `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check`가 통과한다.
