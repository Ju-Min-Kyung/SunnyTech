# 책임과 데이터 흐름

공개 API·CSV → 정제·지역별 집계 → 가상 발전소별 발전량·매출 → 월 정산 입력 → Spring Batch 지급 → 개인별 원장·포트폴리오.

금융 상태는 Spring 백엔드와 MySQL 트랜잭션에서 관리한다. AI 분석은 같은 발전 데이터를 읽어 예상 발전량·배당·조각 가치를 계산한다. 예측 결과는 조회용이며 정산 입력은 확정한 월 자료에서 가져온다. 화면과 서버 간 계약은 docs/openapi.yaml에서 관리한다.

## 실행 경계

- `backend/api`는 상시 실행하며 마지막으로 검증된 집계와 기준 시각을 조회한다.
- `backend/batch`는 필요할 때 실행하고 종료한다. 수집·정제와 정산·지급은 별개의 Spring Batch Job으로 구현한다. 스케줄러가 작업명과 대상 기간을 지정하며 수집 재실행은 지급을 호출하지 않는다.
- `ai/`는 집계 결과를 읽어 예측을 갱신한다. 정산은 필수 월 자료가 완비됐을 때 진행한다.

`backend/`에서 `./gradlew :api:bootJar :batch:bootJar`로 독립 실행 JAR을 만든다. 개발 시 API는 `./gradlew :api:bootRun`으로 시작한다. 배치는 MySQL 접속 환경 변수 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`와 Batch 메타데이터 테이블을 준비한 뒤 `./gradlew :batch:bootRun`으로 시작한다. 현재는 두 앱의 진입점만 있다.
