-- 운영 첫 봉사 수집(2026-12-20 03:18 KST)에서 1365·VMS 요청이 주소 API 서버로 나가 아무것도 읽지 못했다
-- (#196 의 RestClient 빈이 수집 클라이언트에 주입됨, #206 으로 03:36 배포에서 고침).
-- 그때 코드는 다 읽지 못한 실행도 성공으로 남겨, 그 기록이 있으면
--   - 다음 수집이 주기만큼 밀리고 (VMS 센터 7일, 모집완료 1일, 목록 6시간)
--   - VMS 모집완료를 1년치 대신 최근 30일만 읽고
--   - 알림 기준선이 DU-IT 행사만으로 잡혀 있다.
-- 그 시간대의 외부 수집 기록과 (목록 기록이 그 시간대면) 알림 기록을 지워 처음 수집처럼 다시 돌게 한다.
-- 03:36 뒤의 정상 기록과 빈 테이블에는 영향이 없다.

DELETE FROM volunteer_sync_states
WHERE task = 'NOTIFY'
  AND EXISTS (
      SELECT 1
      FROM (SELECT task
            FROM volunteer_sync_states
            WHERE task IN ('V1365_LIST', 'VMS_LIST')
              AND last_succeeded_at < '2026-12-20 03:36:00') AS failed_first_run
  );

DELETE FROM volunteer_sync_states
WHERE task IN ('V1365_LIST', 'V1365_DETAIL', 'VMS_CENTERS', 'VMS_LIST', 'VMS_CLOSED', 'VMS_DETAIL')
  AND last_succeeded_at < '2026-12-20 03:36:00';
