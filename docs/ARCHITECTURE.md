# 책임과 데이터 흐름

실제 발전소별 계측 데이터와 시장 가격 → 출처·설비 식별 및 단위 검증 → 발전소별 발전 실적·모의 매출 → 월 정산 입력 → Spring Batch 지급 → 개인별 원장·포트폴리오.

서비스 기준은 서버의 현재 시각이며 조회·월 경계는 한국 시간으로 해석한다. 원천 측정 구간과 수집 시각을 따로 보존한다. 수집 지연 시 마지막으로 확인한 측정 구간을 표시하고, 필수 구간이 누락되면 월말 배당 권리만 확정하고 정산을 보류한다. 기존 지역별 설비 용량 환산 지침은 실적 산정에 적용하지 않는다.

금융 상태는 Spring 백엔드와 MySQL 트랜잭션에서 관리한다. AI 분석은 같은 발전 데이터를 읽어 예상 발전량·배당·조각 가치를 계산한다. 예측 결과는 조회용이며 정산 입력은 확정한 월 자료에서 가져온다. 화면과 서버 간 계약은 docs/openapi.yaml에서 관리한다.

## 실행 경계

- `backend/api`는 상시 실행하며 마지막으로 검증된 집계와 기준 시각을 조회한다.
- `backend/batch`는 필요할 때 실행하고 종료한다. 수집·정제와 정산·지급은 별개의 Spring Batch Job으로 구현한다. 스케줄러가 작업명과 대상 기간을 지정하며 수집 재실행은 지급을 호출하지 않는다.
- `ai/`는 집계 결과를 읽어 예측을 갱신한다. 정산은 필수 월 자료가 완비됐을 때 진행한다.

`backend/`에서 `./gradlew :api:bootJar :batch:bootJar`로 독립 실행 JAR을 만든다. 개발 시 API는 `./gradlew :api:bootRun`으로 시작한다. 배치는 MySQL 접속 환경 변수 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`와 Batch 메타데이터 테이블을 준비한 뒤 `./gradlew :batch:bootRun`으로 시작한다. 팀 로컬 DB는 [MySQL Compose 실행 안내](../infra/mysql/README.md)에 따라 준비한다. 업무 테이블의 컬럼과 관계는 [최종 ERD](ERD.md), 발전량 수집 절차는 [남동발전 배치 안내](../backend/batch/KOEN.md)에 있다.
