# dev 질문·답변 판정

이 규칙은 **dev 단독 프로필**에서만 쓴다. 외부 판정기로 본문을 보내지 않는다.
정규화한 본문에 `차단시험`이 붙어 있으면 차단한다. `차단 시험`처럼 공백이 있으면
허용한다. 사진 자체는 검사하지 않는다. 운영 판정으로 사용하면 안 된다.

## 등록과 승격

1. dev DB가 맞고 매칭 작업을 소비하는 앱이 한 대인지 확인한다. 별도 승인 뒤
   배포를 먼저 한다. 승격된 release가 하나도 없으면 본문 질문이 503으로
   거절되는 것이 정상이다.
2. 같은 브라우저에서 `/admin/login`, OTP, 필요한 초기 비밀번호 변경을 마친다.
   `ROLE_OPERATOR` 세션이 필요하다. `GET /admin/csrf`의 `headerName`과 `token`을
   같은 세션의 POST 헤더에 사용한다. 세션이 바뀌면 다시 받는다.
3. `GET /admin/filtering/releases`로 같은 조합이 있는지 확인한다. 없다면 같은
   경로에 아래 JSON을 POST한다. `201 CANDIDATE`를 확인한다.

   ```json
   {
     "normalizationRef": "normalization-v1",
     "localRulesetRef": "dev-provider-rules-v1",
     "categoryMappingRef": "dev-flagged-v1",
     "modelSnapshot": "dev-rule-model-v1"
   }
   ```

4. 같은 후보의 `/admin/filtering/releases/{releaseId}` 아래 경로에 차례대로
   POST한다. 매번 `reasonCode`(1~30자), `reasonText`(1~500자)에 실제 확인
   근거를 보낸다.

   | 경로 끝 | 응답 상태 |
   | --- | --- |
   | `/offline-evaluation` | `OFFLINE_EVALUATED` |
   | `/shadow` | `SHADOW` |
   | `/canary` | `CANARY` |
   | `/promote` | `PROMOTED` |

   상태 이름만으로 검증이 끝나는 것은 아니다. 확인 근거와 다음 단계 승인이
   없으면 멈춘다. 승격 뒤 합성 계정으로 차단 질문이 미전달되는지, 허용 질문에
   답변하고 공감했을 때 각각 알림이 생기는지 확인한다.
5. 중간에 끊기면 목록 또는 `GET /admin/filtering/releases/{releaseId}`로 조합과
   상태를 다시 읽고 다음 단계만 한다. 후보가 둘 이상이라 구분되지 않으면
   멈춘다. 이미 `PROMOTED`면 승격을 반복하지 않는다.

## 질문이 멈췄을 때

dev DB에서 아래 읽기 전용 집계를 확인한다. 본문이나 개별 식별자는 조회하지 않는다.

```sql
SELECT count(*) AS promoted FROM filter_release WHERE status = 'PROMOTED';

SELECT p.status, p.moderation_status, j.status AS job_status,
       j.logical_attempt_count, j.deadline_at <= CURRENT_TIMESTAMP AS overdue,
       count(*) AS jobs
FROM direction_post p JOIN filter_job j ON j.target_id = p.id
WHERE j.target_type = 'DIRECTION_POST'
GROUP BY 1, 2, 3, 4, 5;

SELECT event_type, status, count(*) FROM outbox_event
WHERE event_type IN ('MODERATION_EXECUTION_REQUESTED', 'MODERATION_VERDICT_READY',
                     'MODERATION_DEADLINE_ELAPSED', 'RECIPIENT_MATCH_REQUESTED')
GROUP BY 1, 2;

SELECT count(DISTINCT p.id) AS passed_but_matching_dead
FROM direction_post p JOIN outbox_event e ON e.aggregate_id = p.id
WHERE p.status = 'MATCHING' AND p.moderation_status = 'PASSED'
  AND e.aggregate_type = 'DIRECTION_POST'
  AND e.event_type = 'RECIPIENT_MATCH_REQUESTED' AND e.status = 'DEAD';
```

- `PENDING`: 실행 요청이 밀렸는지, 판정 결과만 아직 소비되지 않았는지 구분한다.
  실패가 반복되면 작업에 고정된 release 조합을 확인한다.
- `MANUAL_REVIEW_REQUIRED`: 담당 운영자가 수동으로 검토한다. `REVIEW_HELD`는
  공개가 아니다. 이후 허용돼도 질문 TTL 안이고 매칭 이벤트가 살아 있어야 전달된다.
- `PASSED`인데 매칭 이벤트가 `DEAD`면 재기동이나 설정 변경으로 살아나지 않는다.
  DB를 직접 고치지 말고 기록한 뒤 새 합성 질문으로 확인한다.

## 문제 발생 시 끄기

발송 시험부터 중지한다. dev의 `qello.filtering.dev-rule.enabled=false`를 적용해
재시작한다. 판정 예약 3개는 빠지고, 만료·넘김을 포함한 나머지 예약 9개는 남는다.
완료된 기록은 남고 미완료 claim은 lease 만료 후 재개할 수 있다. 판정 대기 질문은
전달되지 않지만, 승격 상태가 남아 있으면 새 질문은 접수될 수 있다.
위치 수집 중에는 좌표 파기 작업이 필요하므로 전역 스케줄링은 끄지 않는다.

이전 정상 release가 `ROLLED_BACK`인 경우에만, 승인 후 **그 이전 release**의
`/rollback`에 같은 사유 필드를 POST한다. 첫 승격을 ‘승격 없음’으로 되돌리는 API는
없다. 삭제하지 말고 OFF와 발송 중지를 유지한다. 되돌려도 기존 job의 release는
바뀌지 않으므로 호환되는 판정 모드나 승인된 수동 검토로 처리한다.
