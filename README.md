# Yubi Fixed Income Engine

**Problem 1 — High-Precision Bond Pricing Engine**

A deterministic, thread-safe, `BigDecimal`-precision fixed-income valuation and analytics engine built with Java 21, Spring Boot 3.5.16, PostgreSQL, and OpenAPI 3.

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
- **Framework**: Spring Boot 3.5.16 (Web, Validation, Data JPA, Actuator)
- **Database**: PostgreSQL 16 (production) / H2 PostgreSQL-mode (`local` profile & integration tests)
- **API Docs**: SpringDoc OpenAPI 2.10.1 (`/swagger-ui.html`, `/v3/api-docs`)
- **Build & Packaging**: Maven 3.9.9 (via Maven Wrapper `./mvnw`), Docker (multi-stage Eclipse Temurin 21 Alpine)
- **Testing & Benchmarking**: JUnit 5, Mockito, MockMvc, and a reproducible `System.nanoTime()` latency/throughput harness (not JMH)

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
  - `PERIODIC`: $DF_i = (1 + y / f)^{-n_i}$, where $n_i$ is the accumulated fraction of nominal coupon periods from settlement to the adjusted payment date. For a regular schedule, this reduces to $w+i$; stub lengths and business-day shifts are included.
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

Measured via `make benchmark` (`BondPricingBenchmarkRunner`) on **Apple Silicon (`aarch64`), macOS 26.5.2, 8 JVM-reported processors, OpenJDK 21.0.7**, on 2026-12-04. The harness used 1,000 pricing warmups, 5,000 pricing measurements, 500 measurements per YTM method, a 10,000-item batch, and 8 threads for 8,000 concurrent requests (10-year semiannual `ACT_ACT_ICMA` bond, 19 future cash flows). This is a single local run from a custom `System.nanoTime()` harness, not JMH; results are environment-specific and are not a substitute for repeated statistical benchmarking. Available memory was not measured.

| Benchmark | p50 | p95 | p99 | Throughput / Notes |
| :--- | :--- | :--- | :--- | :--- |
| **Single-Bond Full Price** | 812.33 µs | 866.42 µs | 1,314.42 µs | Schedule + DCF + Accrued |
| **Precomputed-Schedule Price** | 780.54 µs | 832.50 µs | 1,278.33 µs | Reuses `CashFlowSchedule` |
| **YTM — Safeguarded Newton** | 8,860.96 µs | 15,256.92 µs | 30,207.92 µs | This run's measured latency |
| **YTM — Pure Bisection** | 34,978.63 µs | 57,597.04 µs | 122,378.96 µs | Correctness baseline |
| **Batch 10,000 (Sequential)** | — | — | — | **9,188.31 ms** (1,088 bonds/sec, ΔHeap 55.02 MB) |
| **Batch 10,000 (ParallelStream)** | — | — | — | **2,703.58 ms** (3,699 bonds/sec) |
| **Concurrent 8-Thread (8,000 reqs)** | 1,452.83 µs | 7,065.79 µs | 13,539.21 µs | **2,217.68 ms** (3,607 reqs/sec) |

## 13. Known Limitations

- **Market Data Persistence**: `InMemoryMarketDataRepository` is in-memory; production deployment should back `MarketDataSnapshotProvider` with PostgreSQL or Redis.
- **Curves**: `BenchmarkYieldCurve` uses piecewise-linear interpolation; cubic spline / Nelson-Siegel-Svensson fitting is not implemented.
- **Instruments**: Fixed-rate and zero-coupon bullet/equal-principal bonds only (no FRNs, callables, or sinking-fund schedules with custom schedules).
- **Framework support**: The assignment asks for Spring Boot 3.x. This project uses 3.5.16, the final 3.x OSS release; production support beyond it needs a supported upgrade path or vendor support.
- **Deployment verification**: The Docker image was built from digest-pinned base images and its local-profile health endpoint returned HTTP 200 on 2026-12-04. A live PostgreSQL deployment was not verified.

## 14. Scalability Analysis

- **Measured baseline**: 1,088 bonds/sec sequential and 3,699/sec on the 8-thread parallel harness (10,000 identical term sheets). No CPU profile was captured, so these results do not prove a specific bottleneck.
- **10x investigation/remediation**: Profile schedule generation, coupon-period time mapping, and `BigDecimalMath.pow`; cache immutable schedules/time maps by complete term-sheet key; batch audit persistence; and use a bounded worker pool. Keep irregular-date discounting exact and benchmark any regular-period recurrence separately.
