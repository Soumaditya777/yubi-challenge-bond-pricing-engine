# Yubi Fixed Income Engine

**Problem 1 — High-Precision Bond Pricing Engine**

A deterministic, thread-safe, `BigDecimal`-precision fixed-income valuation and analytics engine built with Java 21, Spring Boot 3.2.5, PostgreSQL, and OpenAPI 3.

---

## 1. Project Overview

The **Yubi Fixed Income Engine** prices fixed-coupon and zero-coupon bonds, generates dynamic cash-flow schedules, solves Yield-to-Maturity (YTM), computes analytical risk sensitivities (Macaulay/Modified Duration, Convexity, DV01, yield shocks), and models price elasticity of demand. The core financial calculation engine (`domain/` and `analytics/`) is completely decoupled from Spring Boot, databases, and external frameworks.

## 2. Problem Definition

Institutional fixed-income platforms require exact reproducibility across settlement dates, day-count conventions, stub periods, and compounding rules without IEEE-754 `double` floating-point drift. Every valuation must uphold strict mathematical invariants (`Clean Price = Dirty Price - Accrued Interest`), reject invalid term sheets or stale market data, and scale cleanly under concurrent batch workloads.

## 3. Capabilities

- **Bond Domain Model**: Fixed-coupon and zero-coupon bonds, `BULLET` and `EQUAL_PRINCIPAL` structures, configurable frequencies (`ANNUAL`, `SEMIANNUAL`, `QUARTERLY`, `MONTHLY`, `ZERO_COUPON`), and strict term-sheet validation.
- **Dynamic Cash-Flow Schedule Generation**: Backward/forward stepping, short and long first/final stubs, month-end roll preservation, leap-year handling, and business-day adjustments (`NONE`, `FOLLOWING`, `MODIFIED_FOLLOWING`, `PRECEDING`) with configurable `HolidayCalendar`.
- **Day-Count Conventions**: `ACT_ACT_ICMA` (explicitly ICMA/ISMA-99), `ACT_360`, `ACT_365_FIXED`, and `THIRTY_360_US` (SIFMA/NASD Bond Basis).
- **High-Precision Valuation**: Pure `BigDecimal` arithmetic (`MathContext.DECIMAL128`, 34 digits intermediate; `RoundingMode.HALF_EVEN` at output) including custom 42-digit `BigDecimalMath.pow(base, exponent)` via `exp(exponent * ln(base))`.
- **Yield-to-Maturity Solver**: Bisection correctness baseline + Safeguarded Newton-Raphson with configurable tolerance, max iterations, and explicit `YieldConvergenceException` on failure.
- **Risk & Demand Analytics**: Analytical Macaulay/Modified Duration, Convexity, DV01, parallel yield-shock repricing vs. 2nd-order Taylor approximation, and an isoelastic/midpoint-arc Demand Elasticity model.
- **Market Data & Replay**: Versioned `MarketDataSnapshot`, `BenchmarkYieldCurve` interpolation, explicit `ACTUAL` vs. `SIMULATED` origin tagging, staleness enforcement, and PostgreSQL/JPA `ValuationAuditEntity` persistence.

## 4. Technology Stack

- **Language**: Java 21 (`--release 21`)
- **Framework**: Spring Boot 3.2.5 (Web, Validation, Data JPA, Actuator)
- **Database**: PostgreSQL 16 (production) / H2 PostgreSQL-mode (`local` profile & integration tests)
- **API Docs**: SpringDoc OpenAPI 2.5.0 (`/swagger-ui.html`, `/v3/api-docs`)
- **Build & Packaging**: Maven 3.9.9 (via Maven Wrapper `./mvnw`), Docker (multi-stage Eclipse Temurin 21 Alpine)
- **Testing & Benchmarking**: JUnit 5, Mockito, MockMvc, JMH 1.37 / reproducible latency harness

## 5. System Architecture

```mermaid
flowchart LR
    Client["REST Client / CLI Runner"] --> Controller["BondController (/api/v1)"]
    Controller --> ExHandler["GlobalExceptionHandler"]
    Controller --> Service["BondValuationService"]
    Service --> MarketRepo["MarketDataSnapshotProvider"]
    Service --> AuditRepo["ValuationAuditRepository (PostgreSQL/JPA)"]
    Service --> CoreEngine["Core Financial Engine (Zero Spring/DB Deps)"]
    CoreEngine --> CFGen["CashFlowGenerator + HolidayCalendar"]
    CoreEngine --> Pricer["BondPricingEngine + BigDecimalMath"]
    CoreEngine --> Solver["YieldToMaturitySolver (Newton + Bisection)"]
    CoreEngine --> Risk["DurationConvexityCalculator + YieldShockAnalyzer"]
    CoreEngine --> Elasticity["DemandElasticityModel"]
```

## 6. Pricing Execution Flow

1. **Validate & Map**: `BondRequest` passes Jakarta Bean Validation and `BondMapper.toDomain(...)` enforces domain invariants (`InvalidBondException`).
2. **Resolve Market Yield**: Either explicit `marketYield` is used, or `MarketDataSnapshot` is fetched by `(snapshotId, version)` and checked against `maxAge` (`StaleMarketDataException` if stale).
3. **Generate Schedule**: `CashFlowGenerator` dynamically builds `allCashFlows`, `futureCashFlows`, and `currentAccrualPeriod`.
4. **Discount & Accrue**: `BondPricingEngine` computes raw `dirtyPrice` in `DECIMAL128`, rounds `dirtyPrice` and `accruedInterest` to 8 decimals (`HALF_EVEN`), and derives `cleanPrice = dirtyPrice - accruedInterest`.
5. **Audit & Respond**: Persists `ValuationAuditEntity` for deterministic replay and returns structured JSON.

## 7. Financial Formulas and Conventions

- **Discount Factors**:
  - `PERIODIC`: $DF_i = (1 + y / f)^{-(w + i)}$, where $w$ is the fractional first period from settlement to next coupon.
  - `ANNUAL`: $DF_i = (1 + y)^{-t_i}$.
  - `CONTINUOUS`: $DF_i = \exp(-y \cdot t_i)$.
- **Clean / Dirty Identity**: $\text{Clean Price} = \text{Dirty Price} - \text{Accrued Interest}$.
- **Duration & Convexity**:
  - $\text{MacDur} = \frac{\sum t_i \cdot PV(CF_i)}{P_{\text{dirty}}}$, $\text{ModDur} = \frac{\text{MacDur}}{1 + y/f}$ (for periodic).
  - $\text{Convexity} = \frac{\sum t_i (t_i + 1/f) PV(CF_i)}{P_{\text{dirty}}(1 + y/f)^2}$, $\text{DV01} = P_{\text{dirty}} \cdot \text{ModDur} \cdot 10^{-4}$.
- **Demand Elasticity**: $Q(P) = Q_0 (P / P_0)^{\epsilon}$, midpoint arc elasticity $E_{\text{arc}} = \frac{\Delta Q / \bar{Q}}{\Delta P / \bar{P}}$, yield-to-demand sensitivity $\frac{1}{Q}\frac{dQ}{dy} = \epsilon (-\text{ModDur})$.
- **Unsupported Conventions**: Floating-rate coupons, inflation-linked indexation, embedded call/put options, and `30E/360` Eurobond basis are not supported and are explicitly rejected or outside scope.

## 8. API Documentation & Examples

Swagger UI is available at `/swagger-ui.html` when running the server.

| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `POST` | `/api/v1/bonds/price` | Dirty, accrued, and clean price |
| `POST` | `/api/v1/bonds/yield` | Solve YTM from clean or dirty price |
| `POST` | `/api/v1/bonds/cashflows` | Generate dynamic cash-flow schedule |
| `POST` | `/api/v1/bonds/sensitivity` | Duration, convexity, DV01, yield shocks |
| `POST` | `/api/v1/bonds/analytics` | Full valuation + risk + demand elasticity |
| `GET` | `/api/v1/health` | Service health check |

**Sample `POST /api/v1/bonds/price` Request**:
```json
{
  "bond": {
    "bondId": "IN-GSEC-2034",
    "faceValue": 1000.00,
    "couponRate": 0.0718,
    "issueDate": "2024-01-15",
    "settlementDate": "2024-09-10",
    "maturityDate": "2034-01-15",
    "couponFrequency": "SEMIANNUAL",
    "dayCountConvention": "ACT_ACT_ICMA",
    "compoundingConvention": "PERIODIC",
    "currency": "INR"
  },
  "marketYield": 0.0695
}
```

## 9. Repository Structure

```text
.
├── README.md
├── SUBMISSION.md
├── Dockerfile
├── Makefile
├── pom.xml
├── mvnw / .mvn/
├── sample-data/sample-bonds.json
├── src/main/java/com/yubi/fixedincome/
│   ├── domain/          (bond, cashflow, pricing, conventions, market)
│   ├── analytics/       (yield, sensitivity, elasticity)
│   ├── application/     (service, dto, validation)
│   ├── infrastructure/  (persistence, marketdata, runner)
│   └── api/             (controller, exception, config)
└── tests/
    ├── unit/
    ├── invariants/
    ├── edgecases/
    ├── integration/
    └── performance/
```

## 10. Setup and Execution

### Netlify Analyst Workbench

Netlify publishes the workbench at `/`. It calculates fixed-rate bullet and zero-coupon bond valuations in the browser using 34-digit decimal arithmetic and half-even rounding. It provides future cash flows and discounted present values, YTM and duration/convexity, exact yield-shock repricing, and independent demand analysis. The workbench uses periodic compounding, backward schedules anchored to maturity, and unadjusted payment dates, with no currency conversion or holiday calendars. The existing Java REST API and its PostgreSQL audit trail are not part of the Netlify deploy.

Run `npm ci` and `npm run dev` to open the workbench locally, or `npm test` to check the calculation and CSV modules. The built-in example uses illustrative terms and a manually entered yield.

For batch pricing, download the CSV template from the workbench. Supply dates as `YYYY-MM-DD`, use percentages rather than decimal rates (`4.8` for 4.8%), and choose frequency and day-count codes from the template and selectors. Compare aggregate prices only across bonds with the same currency and comparable face values. Files and results are processed in the browser and are not saved across reloads.

There is no live quote feed. A session snapshot must include the source, version, UTC timestamp, origin, and yield. A selected snapshot is rejected if missing, future-dated, or older than 60 minutes; manual yields are explicitly labeled unverified.

### One-Command End-to-End Execution
```bash
make run
```
Builds the project, initializes the `local` profile database, loads `sample-data/sample-bonds.json`, executes pricing, YTM round-trips, duration/convexity, and demand elasticity, persists audit records, and prints verifiable results (completes in ~5–15 seconds).

### Production PostgreSQL Execution
```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/yubi_fixed_income
export SPRING_DATASOURCE_USERNAME=yubi
export SPRING_DATASOURCE_PASSWORD=<your-password>
./mvnw spring-boot:run
```

### Docker
```bash
docker build -t yubi-fixed-income-engine:1.0.0 .
docker run -p 8080:8080 -e SPRING_PROFILES_ACTIVE=local yubi-fixed-income-engine:1.0.0
```

## 11. Test Instructions

```bash
make test
```
Runs all JUnit 5 suites across `tests/unit`, `tests/invariants`, `tests/edgecases`, and `tests/integration`.

## 12. Actual Benchmark Results

Executed via `make benchmark` (`BondPricingBenchmarkRunner`) on **Apple Silicon (`aarch64`), 8 CPU cores, 8 GB RAM, OpenJDK 24.0.1 (`--release 21`)**, 1,000 warmup iterations, 5,000 measurement iterations (10-year semiannual `ACT_ACT_ICMA` bond, 19 future cash flows):

| Benchmark | p50 | p95 | p99 | Throughput / Notes |
| :--- | :--- | :--- | :--- | :--- |
| **Single-Bond Full Price** | 406.58 µs | 474.46 µs | 763.21 µs | Schedule + DCF + Accrued |
| **Precomputed-Schedule Price** | 397.25 µs | 451.17 µs | 712.21 µs | Reuses `CashFlowSchedule` |
| **YTM — Safeguarded Newton** | 3,993.08 µs | 4,417.96 µs | 4,815.33 µs | **4.32x faster** than Bisection |
| **YTM — Pure Bisection** | 17,232.58 µs | 18,366.00 µs | 20,253.92 µs | Correctness baseline |
| **Batch 10,000 (Sequential)** | — | — | — | **4,221.16 ms** (2,369 bonds/sec, ΔHeap 57.52 MB) |
| **Batch 10,000 (ParallelStream)** | — | — | — | **913.38 ms** (10,948 bonds/sec, **4.62x speedup**) |
| **Concurrent 8-Thread (8,000 reqs)** | 449.96 µs | 1,986.96 µs | 5,006.33 µs | **814.88 ms** (9,817 reqs/sec) |

## 13. Known Limitations

- **Market Data Persistence**: `InMemoryMarketDataRepository` is in-memory; production deployment should back `MarketDataSnapshotProvider` with PostgreSQL or Redis.
- **Curves**: `BenchmarkYieldCurve` uses piecewise-linear interpolation; cubic spline / Nelson-Siegel-Svensson fitting is not implemented.
- **Instruments**: Fixed-rate and zero-coupon bullet/equal-principal bonds only (no FRNs, callables, or sinking-fund schedules with custom schedules).

## 14. Scalability Analysis

- **Current Bottleneck at 10x Load**: Generating `CashFlowSchedule` per request allocates `LocalDate` and `BigDecimal` objects, and `BigDecimalMath.pow` executes ~35–40 `BigDecimal` multiplications/divisions per cash flow.
- **10x Remediation**:
  1. Cache immutable `CashFlowSchedule` instances keyed by bond term-sheet hash (already supported by `BondPricingEngine.price(bond, yield, schedule)`, which eliminates schedule regeneration).
  2. Batch-insert `ValuationAuditEntity` asynchronously via a bounded queue or JDBC batching (`hibernate.jdbc.batch_size=50`).
  3. Partition portfolio pricing across worker threads (`parallelStream` or bounded `ForkJoinPool`) since all domain calculators are stateless and immutable.
