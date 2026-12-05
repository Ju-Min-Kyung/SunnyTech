# SunnyTech 최종 ERD

업무 테이블은 19개다. 전체 관계와 컬럼을 한 도식에 표시했다. [Mermaid 원본](ERD.mmd) · [관계만 보기](ERD-overview.mmd) · [거래·정산 규칙](BUSINESS_RULES.md)

| 영역 | 기존 설계에서 달라진 점 |
| --- | --- |
| 발전소와 상품 | 발전소 하나가 투자 대상 하나다. 기존 product의 발행 조건과 plant_cost의 고정 월 운영비를 plant에 두고 가격 이력은 plant_price로 관리한다. |
| 수집 | import_job과 observation 기반 버전 관리에서 operation_log 및 발전량·SMP·REC 전용 테이블로 전환한다. 원본 파일의 참조와 계산 입력을 보존한다. |
| 정산 | plant_month는 월간 조회용 집계다. settlement는 확정에 사용한 입력과 배분 결과를 보존하고 dividend는 시간별 수익과 개인별 조각·초로 계산한 개인 몫을 기록한다. |
| 원장 | holding은 현재 보유량, unit_entry는 조각 이동 내역이다. cash_entry는 가상 자금 이동을 기록한다. |

개인 계좌는 회원당 최대 하나다. 발전소 거래·배당 계좌에는 회원이 없으므로 member 쪽 관계를 선택으로 표시했다. 현재 가격은 (plant.id, current_version), 체결 가격은 (trade.plant_id, price_version)으로 같은 발전소의 가격 버전을 참조한다. 발전소·월이 같은 집계와 정산은 각각 갱신 시점과 확정 시점이 다를 수 있다.

```mermaid
erDiagram
    member |o--o| account : owns
    member ||--o{ trade : requests
    member |o--o{ operation_log : requests
    plant |o--o{ account : manages
    plant ||--o{ plant_price : prices
    plant_price |o--o| plant : current_price
    plant ||--o{ holding : holdings
    plant ||--o{ trade : trades
    plant ||--o{ generation_hourly : generates
    plant ||--o{ forecast : predicts
    plant ||--o{ valuation : evaluates
    plant ||--o{ settlement : settles
    plant ||--o{ plant_month : aggregates
    account ||--o{ holding : holds
    account ||--o{ trade : executes
    account ||--o{ cash_entry : records
    account ||--o{ dividend : receives
    holding ||--o{ unit_entry : records
    trade |o--|| ledger_event : trade_event
    dividend |o--o| ledger_event : payout_event
    settlement |o--o| ledger_event : revenue_event
    account |o--o| ledger_event : funding_event
    plant |o--o| ledger_event : issue_event
    ledger_event ||--o{ cash_entry : cash_changes
    ledger_event ||--o{ unit_entry : unit_changes
    plant_price ||--o{ trade : applied_price
    forecast ||--|{ forecast_month : contains
    forecast |o--o{ valuation : supports
    valuation ||--o{ plant_price : determines
    settlement ||--o{ dividend : distributes
    settlement |o--o{ operation_log : executes
    operation_log ||--o{ generation_hourly : imports
    operation_log ||--o{ smp_hourly : imports
    operation_log ||--o{ rec_daily : imports

    member {
        BIGINT id PK
        VARCHAR email UK
        VARCHAR password_hash
        VARCHAR role
        VARCHAR status
        DATETIME created_at
        DATETIME updated_at
    }

    account {
        BIGINT id PK
        BIGINT member_id FK
        BIGINT plant_id FK
        VARCHAR kind
        BIGINT initial_cash_krw
        BIGINT balance_krw
        DATETIME created_at
        DATETIME updated_at
    }

    ledger_event {
        BIGINT id PK
        VARCHAR kind
        BIGINT trade_id FK
        BIGINT dividend_id FK
        BIGINT settlement_id FK
        BIGINT funded_account_id FK
        BIGINT issued_plant_id FK
        DATETIME created_at
    }

    cash_entry {
        BIGINT id PK
        BIGINT event_id FK
        BIGINT account_id FK
        BIGINT delta_krw
        BIGINT balance_after_krw
        DATETIME created_at
    }

    unit_entry {
        BIGINT id PK
        BIGINT event_id FK
        BIGINT account_id FK
        BIGINT plant_id FK
        BIGINT delta_units
        BIGINT quantity_after
        DATETIME created_at
    }

    plant {
        BIGINT id PK
        VARCHAR source_code
        VARCHAR external_id
        VARCHAR name
        TEXT description
        VARCHAR region
        VARCHAR market_region
        DECIMAL capacity_kw
        DECIMAL rec_weight
        BIGINT monthly_cost_krw
        DATE operation_start_date
        DATE operation_end_date
        BIGINT target_initial_price_krw
        DECIMAL discount_rate_pct
        BIGINT total_issued_units
        VARCHAR current_version FK
        BIGINT last_trade_seq
        VARCHAR operation_status
        DATETIME issued_at
        DATETIME created_at
        DATETIME updated_at
    }

    plant_price {
        BIGINT plant_id PK, FK
        VARCHAR version PK
        BIGINT valuation_id FK
        BIGINT unit_price_krw
        VARCHAR trading_status
        VARCHAR change_reason
        DATETIME effective_at
        DATETIME valid_until_at
    }

    holding {
        BIGINT account_id PK, FK
        BIGINT plant_id PK, FK
        BIGINT quantity
        BIGINT acquisition_cost_krw
        DATETIME updated_at
    }

    trade {
        BIGINT id PK
        BIGINT member_id FK
        BIGINT account_id FK
        BIGINT plant_id FK
        VARCHAR price_version FK
        BIGINT trade_seq
        VARCHAR idempotency_key
        CHAR request_hash
        VARCHAR side
        BIGINT quantity
        BIGINT unit_price_krw
        BIGINT amount_krw
        BIGINT acquisition_cost_krw
        BIGINT realized_pnl_krw
        BIGINT remaining_cash_krw
        BIGINT holding_quantity
        DATETIME executed_at
    }

    generation_hourly {
        BIGINT id PK
        BIGINT plant_id FK
        BIGINT import_log_id FK
        DATETIME hour_at
        DECIMAL generation_kwh
        VARCHAR source_code
        VARCHAR data_status
        DATETIME published_at
        DATETIME received_at
        DATETIME updated_at
    }

    smp_hourly {
        BIGINT id PK
        BIGINT import_log_id FK
        VARCHAR market_region
        DATETIME hour_at
        DECIMAL price_krw_per_kwh
        VARCHAR source_code
        VARCHAR data_status
        DATETIME published_at
        DATETIME received_at
        DATETIME updated_at
    }

    rec_daily {
        BIGINT id PK
        BIGINT import_log_id FK
        VARCHAR market_region
        DATE trade_date
        DECIMAL average_price_krw
        BIGINT trade_volume
        VARCHAR source_code
        VARCHAR data_status
        DATETIME published_at
        DATETIME received_at
        DATETIME updated_at
    }

    forecast {
        BIGINT id PK
        BIGINT plant_id FK
        DATETIME as_of
        DATETIME data_as_of
        DATE start_month
        INT horizon_months
        VARCHAR model_version
        CHAR input_hash UK
        JSON inputs_json
        JSON assumptions_json
        JSON warnings_json
        DATETIME created_at
    }

    forecast_month {
        BIGINT forecast_id PK, FK
        DATE target_month PK
        DECIMAL generation_kwh
        DECIMAL smp_price_krw_per_kwh
        DECIMAL rec_price_krw
    }

    valuation {
        BIGINT id PK
        BIGINT plant_id FK
        BIGINT forecast_id FK
        BIGINT estimated_plant_value_krw
        DECIMAL discount_rate_pct
        DECIMAL remaining_years_decimal
        BIGINT annual_dividend_per_unit_krw
        JSON assumptions_json
        VARCHAR risk_level
        JSON risk_json
        JSON explanation_json
        VARCHAR valuation_status
        VARCHAR analysis_status
        VARCHAR failure_code
        DATETIME valued_at
        DATETIME generated_at
    }

    settlement {
        BIGINT id PK
        BIGINT plant_id FK
        DATE settlement_month
        DATETIME period_start_at
        DATETIME period_end_at
        BIGINT settlement_duration_seconds
        DECIMAL generation_kwh
        DECIMAL weighted_smp_price
        BIGINT smp_revenue_krw
        DECIMAL rec_quantity
        DECIMAL rec_price_krw
        BIGINT rec_revenue_krw
        BIGINT total_revenue_krw
        BIGINT operating_cost_krw
        BIGINT operating_pnl_krw
        BIGINT distributable_income_krw
        BIGINT total_issued_units
        BIGINT platform_unit_seconds
        DECIMAL platform_allocated_pnl_krw
        DECIMAL allocation_factor
        BIGINT platform_amount_krw
        BIGINT rounding_remainder_krw
        BIGINT cutoff_trade_seq
        DATETIME data_as_of
        JSON inputs_json
        DATETIME snapshot_fixed_at
        JSON missing_sources_json
        VARCHAR status
        DATETIME completed_at
        DATETIME created_at
    }

    dividend {
        BIGINT id PK
        BIGINT settlement_id FK
        BIGINT account_id FK
        BIGINT holding_unit_seconds
        DECIMAL allocated_smp_revenue_krw
        DECIMAL allocated_rec_revenue_krw
        DECIMAL allocated_operating_cost_krw
        DECIMAL allocated_pnl_krw
        BIGINT scheduled_amount_krw
        BIGINT paid_amount_krw
        VARCHAR status
        VARCHAR failure_code
        DATETIME paid_at
        DATETIME created_at
    }

    operation_log {
        BIGINT id PK
        BIGINT member_id FK
        BIGINT settlement_id FK
        BIGINT job_execution_id UK
        VARCHAR operation_type
        VARCHAR data_source
        VARCHAR mode
        DATE from_date
        DATE to_date
        VARCHAR active_range_key UK
        JSON source_manifest_json
        JSON request_json
        JSON result_json
        VARCHAR status
        VARCHAR failure_code
        TEXT error_message
        DATETIME requested_at
        DATETIME started_at
        DATETIME completed_at
    }

    plant_month {
        BIGINT plant_id PK, FK
        DATE target_month PK
        DECIMAL generation_kwh
        DECIMAL weighted_smp_price
        BIGINT smp_revenue_krw
        DECIMAL rec_quantity
        DECIMAL rec_price_krw
        BIGINT rec_revenue_krw
        BIGINT total_revenue_krw
        BIGINT operating_cost_krw
        VARCHAR data_status
        DATETIME data_as_of
        DATETIME updated_at
    }
```
