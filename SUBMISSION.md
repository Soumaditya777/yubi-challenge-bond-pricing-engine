Submission Header: Problem 1 – High-Precision Bond Pricing Engine

Candidate Name: Soumaditya Das

Institution & Roll Identifier: VIT-AP University | 23BCE7817

GitHub Repository Link: https://github.com/Soumaditya777/yubi-challenge-bond-pricing-engine

Target Commit Hash: HEAD of main branch (printed upon push)

---

## 1. Problem Definition

Institutional fixed-income platforms require deterministic, audit-grade bond valuation across heterogeneous term sheets (frequencies, day-count conventions, stub periods, compounding rules) without IEEE-754 `double` precision drift. The engine must uphold strict accounting identities (`Clean = Dirty - Accrued`), reject invalid term sheets or stale market data, solve Yield-to-Maturity (YTM) reliably, quantify interest-rate risk and demand elasticity, and scale under concurrent batch workloads.

## 2. Solution Approach with Use Case

**Use Case**: A treasury desk prices an Indian G-Sec (`IN-GSEC-2034`, semiannual, `ACT_ACT_ICMA`) from a versioned market-data snapshot, solves YTM from clean price, evaluates ±100 bps shock scenarios, and estimates primary-market demand elasticity.

**User Workflow**:
1. Submit bond term sheet and yield (or `snapshotId`) to `POST /api/v1/bonds/price`.
2. Engine validates terms, checks snapshot freshness, generates the cash-flow schedule, and computes `Dirty`, `Accrued`, and `Clean` prices.
3. Persist valuation metadata to `valuation_audit` for deterministic replay.
4. Query `/yield`, `/cashflows`, `/sensitivity`, and `/analytics` as needed, or run `make run` for automated end-to-end sample evaluation.

**Trade-off**: Selected pure `BigDecimal` (`DECIMAL128`, 34 digits) over `double`—sacrificing raw hardware FPU speed in exchange for zero binary rounding drift and exact accounting identities.

## 3. User Interface Design

The system exposes a headless REST API documented via SpringDoc OpenAPI 3 (`/swagger-ui.html`) and a deterministic CLI evaluation runner (`make run`) outputting structured valuation, YTM round-trip, duration/convexity, and elasticity reports.

## 4. System Architecture & Technical Approach

The financial core (`domain/` and `analytics/`) is completely decoupled from Spring Boot and PostgreSQL:
- **Precision & Math**: `PrecisionPolicy` mandates `DECIMAL128` intermediates and `HALF_EVEN` outputs (8-decimal prices, 10-decimal rates). `BigDecimalMath.pow` computes fractional powers via 42-digit `exp(exponent * ln(base))` using argument reduction and Taylor series—zero `double` conversions.
- **Schedule & Conventions**: `CashFlowGenerator` dynamically steps periods with month-end roll preservation, short/long stubs, and `HolidayCalendar` business-day adjustments (`ACT_ACT_ICMA`, `ACT_360`, `ACT_365_FIXED`, `THIRTY_360_US`).
- **YTM Solver**: `YieldToMaturitySolver` pairs a Bisection correctness baseline with Safeguarded Newton-Raphson using exact analytical `dP/dy`.
- **Analytics**: `DurationConvexityCalculator` computes analytical Macaulay/Modified Duration, Convexity, and DV01; `DemandElasticityModel` (decoupled from valuation) models isoelastic demand $Q(P)=Q_0(P/P_0)^{\epsilon}$, midpoint arc elasticity, and yield-to-demand sensitivity.

## 5. Invariants, Concurrency & Edge Conditions

`SystemInvariantsTest` and `AdversarialEdgeCasesTest` prove 12 invariants and adversarial cases:
- `Clean == Dirty - Accrued` across all yields and conventions.
- Chronological, duplicate-free schedules with full principal repayment at maturity.
- Strict monotonicity of price vs. yield; analytical sensitivities verified against central finite differences.
- Randomized 25-trial price-yield-price round-trips within `1E-5` price / `1E-7` yield tolerance.
- Explicit rejection (`InvalidBondException`, `InvalidYieldException`, `StaleMarketDataException`, `YieldConvergenceException`) on negative face values, leap-year/Feb-EOM edge cases, unbracketable prices, and stale snapshots.
- Stateless, immutable domain objects verified under 8-thread concurrent stress (`200` parallel tasks).

## 6. Empirical Benchmarks & Performance Metrics

Measured via `BondPricingBenchmarkRunner` on **Apple Silicon (`aarch64`), 8 cores, 8 GB RAM, OpenJDK 24.0.1 (`--release 21`)**, 1,000 warmup / 5,000 measured iterations (10Y semiannual `ACT_ACT_ICMA` bond):
- **Single-Bond Full Price**: `p50 = 406.58 µs`, `p95 = 474.46 µs`, `p99 = 763.21 µs`
- **Precomputed-Schedule Price**: `p50 = 397.25 µs`, `p95 = 451.17 µs`, `p99 = 712.21 µs`
- **YTM Solver**: Safeguarded Newton `p50 = 3,993.08 µs` vs. Bisection `p50 = 17,232.58 µs` (**4.32× speedup**)
- **Batch 10,000 Bonds**: Sequential `4,221.16 ms` (`2,369 bonds/sec`, ΔHeap `57.52 MB`) vs. ParallelStream `913.38 ms` (`10,948 bonds/sec`, **4.62× speedup**)
- **Concurrent 8-Thread (8,000 reqs)**: `814.88 ms` (`9,817 reqs/sec`), `p50 = 449.96 µs`, `p99 = 5,006.33 µs`

## 7. Trade-Off Analysis & Scalability Limits

- **Trade-offs**: In-memory versioned snapshots (`InMemoryMarketDataRepository`) prioritize deterministic replay speed; `BigDecimalMath.pow` prioritizes precision over allocation-free throughput.
- **10× Bottlenecks & Remediation**: Calling `BigDecimalMath.pow` per cash flow dominates CPU (`~400 µs/bond`) and heap churn (`57.5 MB/10k`). At 10× scale: (1) use recurrence `DF_i = DF_{i-1} / (1 + y/f)` after computing `DF_0` once, cutting transcendental calls from $N$ to $1$; (2) cache immutable `CashFlowSchedule`s; (3) batch-persist audit logs asynchronously.

## 8. AI Assistance Audit Log

- **Tools Used**: Antigravity AI coding assistant (Gemini).
- **Assisted Tasks**: Boilerplate DTOs, Spring Boot configuration, JUnit 5 test scaffolding, and benchmark harness.
- **Genuine AI Bug & Fix**: In the initial `BondPricingBenchmarkRunner`, the AI-generated batch benchmark used `batch.stream().map(b -> engine.price(b, yield)).count()`, which reported an implausible `1.13 ms` for 10,000 bonds (`8.8M bonds/sec`).
  - **Diagnosis**: Java 9+ `Stream.count()` short-circuits and elides `map()` on sized `ArrayList` sources when the element count is known.
  - **Correction & Verification**: Replaced `.count()` with `.map(...).reduce(BigDecimal.ZERO, BigDecimal::add)` and asserted sequential/parallel sum parity; re-running produced physically consistent results (`4,221.16 ms` sequential, `913.38 ms` parallel).
