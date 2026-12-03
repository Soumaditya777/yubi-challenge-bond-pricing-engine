package com.yubi.fixedincome.performance;

import com.yubi.fixedincome.analytics.yield.YieldToMaturitySolver;
import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.cashflow.CashFlowGenerator;
import com.yubi.fixedincome.domain.cashflow.CashFlowSchedule;
import com.yubi.fixedincome.domain.conventions.CompoundingConvention;
import com.yubi.fixedincome.domain.conventions.CouponFrequency;
import com.yubi.fixedincome.domain.conventions.DayCountConvention;
import com.yubi.fixedincome.domain.pricing.BondPricingEngine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Reproducible microbenchmark and throughput harness for the Yubi Fixed Income Engine.
 * Execute via: {@code make benchmark} or {@code ./mvnw test -Dtest=BondPricingBenchmarkRunner}.
 */
public class BondPricingBenchmarkRunner {

    private static final int WARMUP_ITERS = 1_000;
    private static final int MEASURE_ITERS = 5_000;
    private static final int BATCH_SIZE = 10_000;
    private static final int CONCURRENCY_THREADS = 8;

    @Test
    void runBenchmarks() throws Exception {
        CashFlowGenerator generator = new CashFlowGenerator();
        BondPricingEngine engine = new BondPricingEngine(generator);
        YieldToMaturitySolver solver = new YieldToMaturitySolver();

        Bond benchmarkBond = Bond.builder()
                .bondId("BENCH-10Y-SEMI")
                .faceValue(new BigDecimal("1000.00"))
                .couponRate(new BigDecimal("0.0718"))
                .issueDate(LocalDate.of(2024, 1, 15))
                .settlementDate(LocalDate.of(2024, 9, 10))
                .maturityDate(LocalDate.of(2034, 1, 15))
                .couponFrequency(CouponFrequency.SEMIANNUAL)
                .dayCountConvention(DayCountConvention.ACT_ACT_ICMA)
                .compoundingConvention(CompoundingConvention.PERIODIC)
                .currency("INR")
                .build();
        BigDecimal yield = new BigDecimal("0.0695");
        CashFlowSchedule precomputedSchedule = generator.generate(benchmarkBond);
        BigDecimal targetClean = engine.price(benchmarkBond, yield, precomputedSchedule).cleanPrice();

        // Warmup
        for (int i = 0; i < WARMUP_ITERS; i++) {
            engine.price(benchmarkBond, yield);
            if (i < 200) {
                solver.solveFromCleanPrice(benchmarkBond, targetClean, YieldToMaturitySolver.DEFAULT_TOLERANCE, 200, true);
                solver.solveFromCleanPrice(benchmarkBond, targetClean, YieldToMaturitySolver.DEFAULT_TOLERANCE, 200, false);
            }
        }

        // 1. Single-bond full pricing latency (schedule + DCF)
        long[] priceLatenciesNs = new long[MEASURE_ITERS];
        for (int i = 0; i < MEASURE_ITERS; i++) {
            long t0 = System.nanoTime();
            engine.price(benchmarkBond, yield);
            priceLatenciesNs[i] = System.nanoTime() - t0;
        }
        Arrays.sort(priceLatenciesNs);

        // 2. Single-bond pricing with precomputed schedule
        long[] precompLatenciesNs = new long[MEASURE_ITERS];
        for (int i = 0; i < MEASURE_ITERS; i++) {
            long t0 = System.nanoTime();
            engine.price(benchmarkBond, yield, precomputedSchedule);
            precompLatenciesNs[i] = System.nanoTime() - t0;
        }
        Arrays.sort(precompLatenciesNs);

        // 3. YTM Solver: Safeguarded Newton vs Bisection (500 iterations)
        int ytmIters = 500;
        long[] newtonNs = new long[ytmIters];
        long[] bisectionNs = new long[ytmIters];
        for (int i = 0; i < ytmIters; i++) {
            long t0 = System.nanoTime();
            solver.solveFromCleanPrice(benchmarkBond, targetClean, YieldToMaturitySolver.DEFAULT_TOLERANCE, 200, true);
            newtonNs[i] = System.nanoTime() - t0;

            long t1 = System.nanoTime();
            solver.solveFromCleanPrice(benchmarkBond, targetClean, YieldToMaturitySolver.DEFAULT_TOLERANCE, 200, false);
            bisectionNs[i] = System.nanoTime() - t1;
        }
        Arrays.sort(newtonNs);
        Arrays.sort(bisectionNs);

        // 4. Batch throughput (10,000 bonds: sequential vs parallel)
        List<Bond> batch = new ArrayList<>(BATCH_SIZE);
        for (int i = 0; i < BATCH_SIZE; i++) {
            batch.add(benchmarkBond);
        }

        System.gc();
        long memBefore = usedMemoryBytes();
        long seqStart = System.nanoTime();
        BigDecimal seqSum = batch.stream()
                .map(b -> engine.price(b, yield).dirtyPrice())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long seqElapsedNs = System.nanoTime() - seqStart;
        long memAfterSeq = usedMemoryBytes();
        if (seqSum.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("Unexpected sum");
        }

        long parStart = System.nanoTime();
        BigDecimal parSum = batch.parallelStream()
                .map(b -> engine.price(b, yield).dirtyPrice())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long parElapsedNs = System.nanoTime() - parStart;
        if (parSum.compareTo(seqSum) != 0) {
            throw new IllegalStateException("Parallel sum mismatch");
        }

        // 5. Concurrent executor throughput (8 threads x 1,000 requests = 8,000 requests)
        ExecutorService pool = Executors.newFixedThreadPool(CONCURRENCY_THREADS);
        int concTasks = 8_000;
        long[] concLatenciesNs = new long[concTasks];
        try {
            List<Callable<Long>> tasks = new ArrayList<>(concTasks);
            for (int i = 0; i < concTasks; i++) {
                tasks.add(() -> {
                    long s = System.nanoTime();
                    engine.price(benchmarkBond, yield);
                    return System.nanoTime() - s;
                });
            }
            long concStart = System.nanoTime();
            List<Future<Long>> futures = pool.invokeAll(tasks);
            for (int i = 0; i < concTasks; i++) {
                concLatenciesNs[i] = futures.get(i).get();
            }
            long concElapsedNs = System.nanoTime() - concStart;
            Arrays.sort(concLatenciesNs);

            double seqThroughput = BATCH_SIZE / (seqElapsedNs / 1e9);
            double parThroughput = BATCH_SIZE / (parElapsedNs / 1e9);
            double concThroughput = concTasks / (concElapsedNs / 1e9);

            System.out.println("=================================================================");
            System.out.println("  YUBI FIXED INCOME ENGINE — EMPIRICAL BENCHMARK REPORT");
            System.out.println("=================================================================");
            System.out.printf("JVM: %s (%s) | Cores: %d | Warmup: %d | Measure: %d%n",
                    System.getProperty("java.version"),
                    System.getProperty("os.arch"),
                    Runtime.getRuntime().availableProcessors(),
                    WARMUP_ITERS, MEASURE_ITERS);
            System.out.printf("1. Single-Bond Full Price (us)       : p50=%.2f | p95=%.2f | p99=%.2f%n",
                    percentileUs(priceLatenciesNs, 0.50),
                    percentileUs(priceLatenciesNs, 0.95),
                    percentileUs(priceLatenciesNs, 0.99));
            System.out.printf("2. Precomputed-Schedule Price (us)   : p50=%.2f | p95=%.2f | p99=%.2f%n",
                    percentileUs(precompLatenciesNs, 0.50),
                    percentileUs(precompLatenciesNs, 0.95),
                    percentileUs(precompLatenciesNs, 0.99));
            System.out.printf("3a. YTM Safeguarded Newton (us)      : p50=%.2f | p95=%.2f | p99=%.2f%n",
                    percentileUs(newtonNs, 0.50),
                    percentileUs(newtonNs, 0.95),
                    percentileUs(newtonNs, 0.99));
            System.out.printf("3b. YTM Pure Bisection (us)          : p50=%.2f | p95=%.2f | p99=%.2f%n",
                    percentileUs(bisectionNs, 0.50),
                    percentileUs(bisectionNs, 0.95),
                    percentileUs(bisectionNs, 0.99));
            System.out.printf("4. Batch 10k Sequential              : %.2f ms (%.0f bonds/sec) | DeltaHeap=%.2f MB%n",
                    seqElapsedNs / 1e6, seqThroughput, Math.max(0, memAfterSeq - memBefore) / (1024.0 * 1024.0));
            System.out.printf("5. Batch 10k ParallelStream          : %.2f ms (%.0f bonds/sec)%n",
                    parElapsedNs / 1e6, parThroughput);
            System.out.printf("6. Concurrent %d-Thread (8k reqs)     : %.2f ms (%.0f reqs/sec) | p50=%.2f us | p95=%.2f us | p99=%.2f us%n",
                    CONCURRENCY_THREADS, concElapsedNs / 1e6, concThroughput,
                    percentileUs(concLatenciesNs, 0.50),
                    percentileUs(concLatenciesNs, 0.95),
                    percentileUs(concLatenciesNs, 0.99));
            System.out.println("=================================================================");
        } finally {
            pool.shutdownNow();
        }
    }

    private static double percentileUs(long[] sortedNs, double p) {
        int idx = Math.min(sortedNs.length - 1, (int) Math.ceil(p * sortedNs.length) - 1);
        return sortedNs[idx] / 1_000.0;
    }

    private static long usedMemoryBytes() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }
}
