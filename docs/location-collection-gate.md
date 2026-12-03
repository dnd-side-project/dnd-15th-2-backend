# 위치 수집 게이트

GitHub Issue `#379`(위치기반서비스 운영 배포 전 점검표 작업 B1)가 만든 게이트의 운영
문서다. 위치기반서비스사업 신고가 수리되기 전에는 서버가 실제 사용자 좌표를 받거나 읽지
않도록 막는다.

## 1. 게이트가 막는 것

`qello.location.collection.enabled`가 `false`(기본값)이면 다음 API가 HTTP 503과
`DIR-APP-008 LOCATION_COLLECTION_DISABLED`로 거부한다.

| API | 거부 이유 |
| --- | --- |
| `PUT /api/v1/direction/presence` | 정확 좌표의 유일한 입력 경로다. `active_user_presence`에 쓰지 않는다. |
| `GET /api/v1/direction/preview` | 발신자 좌표를 읽어 후보 수를 계산한다. |
| `POST /api/v1/direction/posts` | 발신자 좌표를 `post_audience.origin_position`에 복사하고 매칭을 요청한다. 같은 멱등키 재요청도 거부한다. |

거부는 서비스 메서드 첫 줄에서 한다. 인증 실패(401)와 요청 형식 오류(400)는 게이트보다
먼저 응답한다. 매칭 worker는 막지 않는다. 게이트가 꺼져 있으면 새 좌표가 들어오지 않기
때문이다.

## 2. 게이트를 켜는 조건

`enabled: true`로 두면 기동 시점에 `LocationCollectionGate`가
`qello.location.collection.lbs-registration-reference`를 검사한다. 값이 없거나 승인 참조로
인정할 수 없으면 **애플리케이션이 기동하지 않는다.** fail-closed다.

참조 값에는 신고 수리 문서 번호나 결재 식별자처럼 추적 가능한 값을 넣는다. 다음 값은
미확인으로 본다.

- 비어 있거나 공백뿐인 값
- `true`, `false`, `yes`, `no`, `y`, `n`, `1`, `0`, `ok`, `done`, `na`, `n/a`, `todo`, `tbd`, `-`
  (대소문자·앞뒤 공백 무시)
- 8자 미만인 값

계정 식별자, 토큰, 서버 주소는 넣지 않는다.

## 3. dev·local 예외

활성 프로필에 `dev` 또는 `local`이 있으면 신고 수리 참조 검사를 생략한다. 두 프로필은
테스트 기기 좌표로 기능을 검증하는 비운영 환경이라 `application-dev.yml`과
`application-local.yml`에서 게이트를 켠다.

별도 플래그가 아니라 프로필로 판단한다. 운영 설정에 플래그가 잘못 들어가도 검사를 건너뛸 수
없게 하기 위해서다. 운영 배포는 `dev`·`local` 프로필을 함께 활성화하지 않는다.

통합 테스트의 `test` 프로필은 예외가 아니다. 테스트 전용 참조 값으로 게이트를 켜서 운영과
같은 검사 경로를 거친다.

## 4. 켜기와 끄기

- 켜기: 신고 수리 후 운영 프로필 설정에 `enabled: true`와 신고 수리 참조를 넣고 재배포한다.
  환경변수로 열지 않고 코드 리뷰를 거친 설정 변경으로만 켠다.
- 끄기: `enabled: false`로 바꾸고 재배포한다. 실행 중 전환은 지원하지 않는다.
- 게이트를 켜려면 좌표 파기 sweep도 켜져 있어야 한다(§6). 켜지 않으면 기동하지 않는다.

## 5. 이 게이트가 하지 않는 것

- 신고 수리 여부를 판단하지 않는다. 참조가 있었다는 사실만 강제한다.
- 이미 저장된 좌표를 지우지 않는다. 시간 기준 파기는 §6의 sweep이 맡는다.
- 위치정보 이용 동의를 확인하지 않는다. 점검표 작업 C9가 다룬다.

## 6. 정확 좌표 파기 (Issue #395, 점검표 C6)

신고서 관리지침 4.4의 파기 기준을 주기 작업 `CoordinatePurgeSweepWorker`로 지킨다.
동의 철회와 탈퇴 요청의 즉시 삭제는 기존 경로가 그대로 맡는다.

| 대상 | 파기 시점 | 방법 |
| --- | --- | --- |
| 위치 갱신 좌표 `active_user_presence` | `expires_at`(관측 시각 + 24시간)이 지난 뒤 | 행 삭제. 수신 허용 여부와 관계없이 지운다 |
| 글 발송 원점 `post_audience.origin_position_ciphertext` | 질문글 `expires_at`(제출 + 12시간)이 지난 뒤 | 암호문만 NULL로 바꾼다. 방향·거리 범위 등 메타데이터는 남긴다 |

- 설정은 `qello.worker.scheduling.coordinate-purge-sweep`이다. 주기(fixed-delay) 1분,
  batch 500행, 실행당 최대 20 batch다. batch는 `FOR UPDATE SKIP LOCKED`로 고르므로
  여러 인스턴스가 함께 돌아도 같은 행을 두 번 처리하지 않는다.
- local·test가 아닌 프로필에서 위치 수집 게이트가 켜져 있으면 `qello.worker.scheduling.enabled`와
  `qello.worker.scheduling.coordinate-purge-sweep.enabled`가 모두 `true`여야 기동한다.
  `CoordinatePurgeRequirement`가 확인한다. dev도 sweep을 켠다.
- 만료 원점 파기는 매칭·멱등 재생·거리 표시에 영향을 주지 않는다. 매칭은 원점을 읽기 전에
  만료를 확인하고, 재생은 audience 메타데이터만, 수신함·답변 거리는 `post_recipient.distance_m`만 쓴다.
- 만료 presence 행이 사라지므로 위치가 오래된 사용자의 발송·미리보기 오류는 `DIR-APP-003` 대신
  `DIR-APP-004`가 된다. 둘 다 409다.

### 최대 잔존 시간

sweep은 앞 실행이 끝난 뒤 1분을 쉬고 다시 돈다. 만료 직후 행은 늦어도 다음 실행에서 지워진다.
실행 한 번은 대상별로 최대 10,000행(500행 × 20 batch)을 처리하고, 만료 10,000건과 만료 전 10,000건을
presence·원점에 각각 둔 측정에서 중앙값 1.2초, 최대 2.3초가 걸렸다(PERF-001, 로컬 PostGIS 1 CPU·4GiB).
따라서 만료 후 지연은 1분 + 실행 두 번, 약 65초이며 아래 표는 2분으로 올려 적는다.

| 대상 | 기준 | 최대 잔존 시간 |
| --- | --- | --- |
| 위치 갱신 좌표 | 서버 수신 시각 | 24시간 2분. 관측 시각은 서버 시각보다 최대 30초 미래일 수 있어 만료가 수신 후 최대 24시간 30초다 |
| 글 발송 원점 | 질문글 제출 시각 | 12시간 2분 |

- 이 값은 대상별 만료 backlog가 실행당 처리량(10,000건) 이하일 때 성립한다. 넘으면 실행이 상한에
  걸렸다는 WARN 로그와 `capped` 지표가 남고, 10,000건마다 한 주기(약 1분)씩 늘어난다.
- 애플리케이션이 멈춰 있는 동안에는 sweep도 돌지 않는다. 재기동 후 첫 실행이 밀린 행을 지운다.
- 더 최근에 관측한 위치를 보내면 기존 행을 새 좌표로 덮어쓰므로 이전 좌표는 그 시점에 사라진다.

### 이 sweep이 하지 않는 것

- `post_recipient`의 거리·방위 파생값 보호(ADR-0009 D9), 운영자 접근 기록 파기, 백업 파기는 범위 밖이다.
- 글 삭제 시 원점을 즉시 지우지 않는다. 만료 시각이 지나면 같은 sweep이 지운다.
