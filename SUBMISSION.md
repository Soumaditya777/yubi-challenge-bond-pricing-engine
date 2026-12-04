Submission Header: Problem 1 – High-Precision Bond Pricing Engine

Candidate Name: Soumaditya Das

Institution & Roll Identifier: VIT-AP University | 23BCE7817

GitHub Repository Link: https://github.com/Soumaditya777/yubi-challenge-bond-pricing-engine

Target Commit Hash: Provide the exact SHA from `git rev-parse HEAD` with the repository URL at submission time; freeze this commit before the deadline.

---

## 1. Problem Definition

Institutional bond valuation must be deterministic across day-count conventions, stubs, and compounding. The engine enforces `Clean = Dirty - Accrued`, rejects invalid or stale inputs, solves YTM, and computes risk and demand elasticity.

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
- **Schedule & Conventions**: `CashFlowGenerator` builds month-end and stub schedules, splits `ACT_ACT_ICMA` across notional coupon periods, and applies `HolidayCalendar` payment shifts. Periodic discount times accumulate nominal-period fractions to adjusted payment dates.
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

Measured on 2026-12-04 with the custom `System.nanoTime()` harness on Apple Silicon (`aarch64`), macOS 26.5.2, 8 JVM-reported processors, OpenJDK 21.0.7; memory was not measured. Setup: 1,000 pricing warmups, 5,000 pricing measurements, 500 per YTM method, 10,000-item batch, 8 threads / 8,000 concurrent requests, 10Y semiannual `ACT_ACT_ICMA` bond. Single-run, environment-specific:
- **Single-Bond Full Price**: `p50 = 812.33 µs`, `p95 = 866.42 µs`, `p99 = 1,314.42 µs`
- **Precomputed-Schedule Price**: `p50 = 780.54 µs`, `p95 = 832.50 µs`, `p99 = 1,278.33 µs`
- **YTM Solver**: Safeguarded Newton `p50 = 8,860.96 µs` vs. Bisection `p50 = 34,978.63 µs`
- **Batch 10,000 Bonds**: Sequential `9,188.31 ms` (`1,088 bonds/sec`, ΔHeap `55.02 MB`) vs. ParallelStream `2,703.58 ms` (`3,699 bonds/sec`)
- **Concurrent 8-Thread (8,000 reqs)**: `2,217.68 ms` (`3,607 reqs/sec`), `p50 = 1,452.83 µs`, `p95 = 7,065.79 µs`, `p99 = 13,539.21 µs`

## 7. Trade-Off Analysis & Scalability Limits

- **Trade-offs**: In-memory versioned snapshots (`InMemoryMarketDataRepository`) prioritize deterministic replay speed; `BigDecimalMath.pow` prioritizes precision over allocation-free throughput.
- **10× Bottlenecks & Remediation**: No CPU profile was captured. Profile schedule generation, time mapping, and `BigDecimalMath.pow`; then cache immutable schedules/time maps, batch audit persistence, and use bounded workers. Benchmark recurrences only for regular periods; retain exact stub and payment-date timing.

## 8. AI Assistance Audit Log

- **Tools Used**: Antigravity (Gemini) and OpenAI Codex.
- **Assisted Tasks**: DTOs, Spring configuration, tests, benchmark harness; Codex also reviewed pricing, fixed schedule/discount-time handling, and updated verification docs.
- **Genuine AI Bug & Fix**: An AI-generated batch benchmark used `stream().map(price).count()`, reporting `1.13 ms` for 10,000 bonds. `count()` elided the sized stream's mapper; replacing it with a sum and checking sequential/parallel parity corrected the flaw.
- **Codex Review Defect**: Codex generated a regression term sheet settling after maturity. Domain validation rejected it; corrected dates now test a preceding-adjusted payment before settlement. The edge suite verifies this case.
