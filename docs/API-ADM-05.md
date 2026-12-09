# API-ADM-05 상품 상태 변경

- 이슈: [#11](https://github.com/sunnytech-kr/SunnyTech/issues/11)
- 원본: [Notion 상세 명세](https://app.notion.com/p/f37b4605f12d837e9fff0150d3b4615e)
- 현재 연동 계약: [OpenAPI](openapi.yaml)의 `changePlantTradingStatus`
- 현재 DB는 `plant` / `plant_price`다. ERD의 `product` 분리 모델은 이번 변경에서 적용하지 않는다.

## 요청과 응답

`PATCH /api/v1/admin/plants/{plantId}/trading-status`는 ADMIN 세션과 `X-CSRF-TOKEN`을 요구한다.

```json
{"status":"SUSPENDED","reason":"신규 투자 일시 중단"}
```

```json
{"plantId":1,"priceVersion":"v14","previousStatus":"ACTIVE","status":"SUSPENDED","buyable":false,"redeemable":true,"updatedAt":"2026-12-02T10:00:00+09:00"}
```

예시의 ID·버전·시각은 가상 값이다. `plantId`는 양수이며 `reason`은 앞뒤 공백 제거 후 1~255자다. 요청 상태는 ACTIVE 또는 SUSPENDED만 허용하며 CLOSED는 400이다.

## 관리자 상태와 가격의 분리

사용자와 확인한 정책에 따라 원본 명세의 상태 변경 시 새 가격 버전 생성 방식을 변경했다. 관리자 상태 변경은 **가격 버전을 바꾸지 않는다.** 가격의 만료 여부와 관리자 상태를 독립적으로 저장·판단한다.

- `plant.admin_trading_status`와 `admin_status_updated_at`에 관리자 상태와 변경 시각을 저장한다.
- `plant_trading_status_history`에 이전·변경 상태, 자유 입력 사유, 당시 가격 버전, 시각을 추가한다. 이전 가격과 이력을 덮어쓰지 않는다.
- 발전소 행을 `SELECT FOR UPDATE`로 잠근 뒤 관리자 상태 갱신과 이력 추가를 한 트랜잭션으로 수행한다. 실패하면 둘 다 롤백한다.
- 기존 가격의 버전·상태 스냅샷·단가·valuation·시작/만료 시각과 `plant.current_version`은 변경하지 않는다.
- 같은 상태 요청은 이력과 변경 시각을 다시 기록하지 않는다. 응답 `priceVersion`은 현재 가격 버전이며 `updatedAt`은 관리자 상태 변경 시각이다.
- 만료되거나 아직 유효하지 않은 가격에서도 중단·재개는 200이다. 실제 거래 가능 플래그는 false다. ACTIVE 변경으로 만료 가격을 되살리지 않는다.
- 미발행, 현재 가격 없음 또는 기존 DRAFT/CLOSED에서는 409다. 상품 청산·CLOSED 전환은 이 API 범위에 포함하지 않는다.

## 기존 데이터와 발행 호환

- V3의 nullable `plant_price.status_change_reason`은 이전 적용 호환을 위해 유지한다. 새 이력은 별도 테이블에 기록한다.
- V4에서 현재 가격의 기존 상태를 관리자 상태로 이관한다. 기존 상태와 가격 유효기간을 보존한다.
- 관리자 상태가 없는 신규 발행 상품은 현재 가격 상태를 초기 상태로 해석한다. 최초 상태 변경부터 독립 저장을 사용한다. 기존 #10의 ACTIVE 발행 INSERT와 호환된다.
- 이관 전 상태 변경시각은 기존 `plant.updated_at`, 이후에는 `admin_status_updated_at`을 사용한다. 메타데이터·가격 변경이 관리자 상태 변경시각을 덮어쓰지 않는다.

## 실제 거래 허용 여부

| 관리자 상태 | 가격 | 매수 | 환매 |
| --- | --- | --- | --- |
| ACTIVE | 유효 | 운영기간 내 가능 | 운영 시작 후 가능 |
| SUSPENDED | 유효 | 불가 | 운영 시작 후 가능 |
| ACTIVE / SUSPENDED | 만료 또는 시작 전 | 불가 | 불가 |

- DB 시각은 UTC, 응답은 KST다. 가격 유효 구간은 시작 포함·만료 제외이며 만료 시각 NULL은 기한 없음이다.
- 운영 시작일 전에는 거래 불가다. 운영 종료일은 KST 날짜 기준 당일까지 포함하며 다음 날부터 매수만 금지한다.
- `redeemable`은 상태·가격·운영기간에 따른 허용 여부다. 수량·보유량·환매 재원의 충분함을 보장하지 않는다.
- 공통 거래 허용 정책에서 관리자 상태를 우선한다. 가격 스냅샷 `trading_status`만 읽어서 거래를 판단하면 안 된다.

## 가격 갱신·거래 기능과의 연동

가격 주기 갱신 배치는 별도 기능이다. 정상 갱신은 새 가격을 적용하고 거래를 이어간다. 갱신 실패 후 기존 가격의 유효시간을 넘으면 매수·환매를 모두 막고, 새 가격 적용 후 관리자 상태에 따라 거래를 허용한다. 이 API에서 갱신 주기나 허용시간을 임의로 정하지 않는다.

- 가격 갱신도 같은 발전소를 잠그고 가격·현재 버전을 원자적으로 갱신한다.
- 가격 갱신은 관리자 상태·사유·상태 변경시각을 수정하지 않는다. 새 가격의 상태 스냅샷은 최신 관리자 상태를 사용한다.
- 관리자 상태가 SUSPENDED면 새 가격에 ACTIVE 스냅샷이 있어도 매수 불가를 유지한다.
- 거래는 같은 락 아래 최신 관리자 상태·가격 버전·유효시간·재고·보유량·재원을 다시 검증한다.
- 이번 변경은 가격 배치나 거래 API 자체를 추가하지 않는다. 테스트에서는 DB에 새 가격을 적용해 상태 보존과 플래그 변화를 검증한다.
- 현금·조각·배당 원장은 변경하지 않으며 기존 배당권과 자동 상환을 처리하지 않는다.

## 오류

| HTTP | code | 조건 |
| --- | --- | --- |
| 400 | INVALID_REQUEST | JSON, ID, 상태(CLOSED 포함) 또는 사유 오류 |
| 401 | UNAUTHORIZED | 유효한 CSRF 토큰을 전달했지만 인증 세션 없음 |
| 403 | FORBIDDEN / INVALID_CSRF_TOKEN | ADMIN 권한 없음 / CSRF 누락·불일치 |
| 404 | PLANT_NOT_FOUND | 발전소 없음 |
| 409 | TRADING_SUSPENDED | 미발행, 현재 가격 없음 또는 기존 DRAFT/CLOSED |

CSRF 검증은 권한 검사보다 먼저 실행돼 비로그인 요청도 토큰 누락 시 403이다. 프론트엔드는 로그인 후 새 CSRF 토큰을 사용한다. CORS는 PATCH를 허용한다.

## 검증 기록

- `./scripts/verify.sh`: 저장소 구조와 8개 API의 요청·응답 예제 검증 통과. Windows에서는 설치된 Python을 `python3` 함수에 연결해 실행했다.
- 상태 변경 통합 테스트 10건 통과. 만료·미래 가격 중단/재개 200과 거래 플래그 false, 가격 버전·이전 가격 행 불변, 자유 입력 사유 이력을 확인했다.
- 새 가격 적용 후 ACTIVE의 거래 허용과 SUSPENDED의 매수 차단 유지를 확인했다. 가격 갱신 배치 실행 결과가 아니라 새 가격을 DB에 적용한 통합 테스트다.
- 동일 요청 8건은 이력을 하나만 생성했고, 중단·재개 혼합 8건의 이력 체인과 최종 상태 일치를 검증했다. 상태 UPDATE 실패 시 추가 이력도 롤백됐다.
- 주입한 Clock으로 가격 시작·만료 정각 및 마이크로초 경계, KST 운영기간 종료일을 검증했다.
- H2 최소 스키마에 V3/V4를 적용했으며 기존 만료 SUSPENDED 데이터의 관리자 상태 이관과 이전 가격 보존을 확인했다. 실제 MySQL 전체 migration·행 잠금 동작은 미검증이다.
- `./gradlew.bat :api:spotlessCheck :api:test :batch:test`: 성공. API 99건 실패·오류 0건(상태 변경 10건 포함), Batch는 변경 없어 UP-TO-DATE다.
- `git diff --check`: 통과.
