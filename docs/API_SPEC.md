# SunnyTech API 명세 초안

기본 경로는 `/api/v1`이다. 아래의 ‘계약 있음’은 OpenAPI에 요청과 응답 예제가 있다는 뜻이다. 나머지는 팀 검토용 제안이다. 모든 사용자는 같은 모의 날짜를 공유한다. Spring 백엔드가 관리하는 공통 모의 시각(KST)을 기준으로 데이터 공개 범위, 거래 시각, 월말 보유량을 결정한다.

| 영역 | 메서드와 경로 | 입력 | 성공 응답의 주요 필드 | 상태 |
| --- | --- | --- | --- | --- |
| 회원 | POST /members | email, password | 201 · memberId | 제안 |
| 로그인 | POST /sessions | email, password | 200 · memberId, 세션 쿠키 | 제안 |
| 상품 목록 | GET /plants | 없음 | 200 · items 배열. 각 항목은 plantId, name, region, capacityKw, unitPriceKrw | 제안 |
| 상품 상세 | GET /plants/{plantId} | plantId | 200 · plantId, name, region, capacityKw, unitPriceKrw, priceVersion, availableUnits | 제안 |
| 발전 실적 | GET /plants/{plantId}/generation | plantId, from, to | 200 · plantId, from, to, generationKwh, source | 계약 있음 |
| AI 분석 | GET /plants/{plantId}/analysis | plantId, horizonMonths(1·3·6·12), units(양의 정수) | 200 · asOf, forecastGenerationKwh, estimatedDividendKrw, estimatedUnitValueKrw, explanation | 제안 |
| 매수·환매 | POST /trades | Idempotency-Key 헤더, plantId, side, quantity, priceVersion | 201 · tradeId, executedAt, quantity, unitPriceKrw, amountKrw | 제안 |
| 거래 내역 | GET /trades | 로그인 계좌 | 200 · items 배열. tradeId, plantId, side, quantity, amountKrw, executedAt | 제안 |
| 자산 요약 | GET /portfolio | 로그인 계좌 | 200 · availableCashKrw, paidDividendsKrw, realizedPnlKrw, unrealizedPnlKrw | 계약 있음 |
| 보유 조각 | GET /portfolio/holdings | 로그인 계좌 | 200 · items 배열. plantId, quantity, acquisitionCostKrw, marketValueKrw | 제안 |
| 배당 내역 | GET /dividends | 로그인 계좌 | 200 · items 배열. plantId, settlementMonth, snapshotUnits, paidAmountKrw, paidAt | 제안 |
| 지급 배치 실행 | POST /admin/settlements/{plantId}/{month}/runs | 관리자 권한, month(YYYY-MM) | 202 · runId, status | 제안 |
| 배치 상태 | GET /admin/settlement-runs/{runId} | 관리자 권한 | 200 · runId, plantId, settlementMonth, status, failureCode | 제안 |

## AI 서버 연동 제안

프론트엔드는 Spring의 상품 분석 API를 호출한다. Spring은 요청을 시작할 때 공통 모의 시각을 한 번 읽고, AI 서버에 내부 요청을 보낸다.

| 호출 주체 | 메서드와 경로 | 요청 | 응답 |
| --- | --- | --- | --- |
| Spring → AI 서버 | POST /internal/v1/plant-analysis | plantId, asOf, horizonMonths, units | asOf, forecastGenerationKwh, estimatedDividendKrw, estimatedUnitValueKrw, explanation |

AI 서버는 asOf까지 공개된 자료로 예측하고 산식으로 예상 배당과 조각 가치를 계산한다. 설명 생성에 실패하면 계산값을 유지한 채 기본 설명을 반환한다. 실제 모의 배당 지급에는 확정 월 자료를 사용한다.

## 발전 실적 조회

예시 요청은 `GET /api/v1/plants/demo-plant-01/generation?from=2025-04-01T00:00:00Z&to=2025-04-02T00:00:00Z`이다. 반환값은 기간 합계 한 건이다. 기간 경계는 시작 포함·종료 제외를 제안한다.

```json
{"plantId":"demo-plant-01","from":"2025-04-01T00:00:00Z","to":"2025-04-02T00:00:00Z","generationKwh":128.4,"source":"SIMULATED"}
```

지역 실적으로 환산한 발전량은 SIMULATED, 개별 발전소에서 측정한 값은 MEASURED다. 결측은 null, 실제 발전량이 0이면 숫자 0을 사용한다. 발전소 10곳은 같은 경로에서 plantId로 구분한다.

## 거래 요청 예시

상품 상세에서 받은 가격 버전과 사용자가 확인한 수량을 전달한다. 계좌는 로그인 세션에서 식별한다.

```http
POST /api/v1/trades
Content-Type: application/json
Idempotency-Key: demo-buy-001

{"plantId":"demo-plant-01","side":"BUY","quantity":2,"priceVersion":"v12"}
```

```json
{"tradeId":"trade-001","executedAt":"2025-04-28T10:00:00+09:00","quantity":2,"unitPriceKrw":10000,"amountKrw":20000}
```

환매는 side에 REDEEM을 전달한다. 같은 계좌·키·본문으로 재시도하면 기존 체결 결과를 반환한다. 가격 버전 변경 시 409를 반환하며 사용자가 새 가격을 확인한 후 새 키로 요청한다.

## 공통 오류 제안

| HTTP | 예시 code | 처리 |
| --- | --- | --- |
| 400 | INVALID_QUANTITY, INVALID_PERIOD | 수량·조회 기간 수정 |
| 401 / 403 | UNAUTHENTICATED / FORBIDDEN | 로그인 또는 관리자 권한 확인 |
| 404 | PLANT_NOT_FOUND | 상품 식별자 확인 |
| 409 | PRICE_CHANGED, IDEMPOTENCY_CONFLICT | 상세 재조회 또는 요청 키와 본문 확인 |
| 409 | INSUFFICIENT_CASH, INSUFFICIENT_INVENTORY, INSUFFICIENT_HOLDINGS, INSUFFICIENT_REDEMPTION_FUNDS | 거래 미체결 사유 표시 |

오류 본문 예시는 `{"code":"PRICE_CHANGED","message":"기준가격이 변경되었습니다."}`이다.

## 정산과 데이터 적재

공개 CSV 적재와 월 매출 산출은 내부 작업으로 둔다. 지급 배치는 발전소·정산월별 확정 입력을 읽고, 다음 달 1일 00시 KST 직전 보유량으로 지급 대상을 정한다. 입력 누락은 보류 사유로 기록한다. 관리자 재실행 시 동일 정산·계좌에 중복 지급하지 않는다. 관리자 식별자와 실행 시각을 감사 기록에 남긴다.

초기 예수금 지급 정책, 로그인 방식, 거래·배당 내역 페이지네이션, 공통 모의 날짜의 진행 속도와 전환 방식은 팀 합의 후 OpenAPI에 반영한다.
