package com.yubi.fixedincome.infrastructure.runner;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yubi.fixedincome.application.dto.AnalyticsRequest;
import com.yubi.fixedincome.application.dto.AnalyticsResponse;
import com.yubi.fixedincome.application.dto.BondRequest;
import com.yubi.fixedincome.application.dto.PriceRequest;
import com.yubi.fixedincome.application.dto.PriceResponse;
import com.yubi.fixedincome.application.dto.YieldRequest;
import com.yubi.fixedincome.application.dto.YieldResponse;
import com.yubi.fixedincome.application.service.BondValuationService;
import com.yubi.fixedincome.infrastructure.persistence.ValuationAuditRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * End-to-end sample evaluation runner invoked by {@code make run}.
 * <p>
 * Loads {@code sample-data/sample-bonds.json}, executes pricing, YTM round-trip solving,
 * sensitivity shocks, and demand elasticity analytics, persists audit records, and prints
 * a verifiable summary report.
 */
@Component
public class SampleEvaluationRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SampleEvaluationRunner.class);

    private final boolean sampleRunEnabled;
    private final String sampleDataPath;
    private final BondValuationService valuationService;
    private final ValuationAuditRepository auditRepository;
    private final ObjectMapper objectMapper;
    private final ApplicationContext context;

    public SampleEvaluationRunner(
            @Value("${yubi.sample-run:false}") boolean sampleRunEnabled,
            @Value("${yubi.sample-data-path:sample-data/sample-bonds.json}") String sampleDataPath,
            BondValuationService valuationService,
            ValuationAuditRepository auditRepository,
            ObjectMapper objectMapper,
            ApplicationContext context) {
        this.sampleRunEnabled = sampleRunEnabled;
        this.sampleDataPath = sampleDataPath;
        this.valuationService = valuationService;
        this.auditRepository = auditRepository;
        this.objectMapper = objectMapper;
        this.context = context;
    }

    @Override
    public void run(String... args) throws Exception {
        if (!sampleRunEnabled) {
            return;
        }

        Path path = Path.of(sampleDataPath);
        if (!Files.exists(path)) {
            throw new IllegalStateException("Sample data file not found: " + path.toAbsolutePath());
        }

        List<SampleScenario> scenarios;
        try (InputStream in = Files.newInputStream(path)) {
            scenarios = objectMapper.readValue(in, new TypeReference<>() {});
        }

        System.out.println("=================================================================");
        System.out.println("  YUBI FIXED INCOME ENGINE — END-TO-END SAMPLE EVALUATION");
        System.out.println("=================================================================");

        for (SampleScenario scenario : scenarios) {
            PriceResponse price = valuationService.priceBond(new PriceRequest(
                    scenario.bond(), scenario.marketYield(), scenario.snapshotId(), null, null));

            YieldResponse solved = valuationService.solveYield(new YieldRequest(
                    scenario.bond(), price.cleanPrice(), true, null, null, true));

            AnalyticsResponse analytics = valuationService.computeAnalytics(new AnalyticsRequest(
                    scenario.bond(), price.marketYield(), 25,
                    new BigDecimal("1000000"), new BigDecimal("-1.50"), List.of(-50, 25, 50)));

            BigDecimal roundTripDiff = price.marketYield().subtract(solved.yieldToMaturity()).abs();

            System.out.printf("%n[%s] (%s, %s, %s)%n",
                    scenario.bond().bondId(),
                    scenario.bond().couponFrequency(),
                    scenario.bond().dayCountConvention(),
                    scenario.bond().currency());
            System.out.printf("  Input/Snapshot Yield : %s%n", price.marketYield());
            System.out.printf("  Dirty Price          : %s%n", price.dirtyPrice());
            System.out.printf("  Accrued Interest     : %s%n", price.accruedInterest());
            System.out.printf("  Clean Price          : %s (Dirty - Accrued = %s)%n",
                    price.cleanPrice(), price.dirtyPrice().subtract(price.accruedInterest()));
            System.out.printf("  Solved YTM           : %s (%s, %d iters, |diff|=%s)%n",
                    solved.yieldToMaturity(), solved.methodUsed(), solved.iterations(), roundTripDiff);
            System.out.printf("  MacDur / ModDur      : %s / %s%n",
                    analytics.riskMetrics().macaulayDuration(), analytics.riskMetrics().modifiedDuration());
            System.out.printf("  Convexity / DV01     : %s / %s%n",
                    analytics.riskMetrics().convexity(), analytics.riskMetrics().dv01());
            System.out.printf("  Elasticity (+25bps)  : dP%%=%s%%, dQ%%=%s%%, E_arc=%s%n",
                    analytics.demandElasticity().priceChangePct(),
                    analytics.demandElasticity().quantityChangePct(),
                    analytics.demandElasticity().arcElasticity());
        }

        long auditCount = auditRepository.count();
        System.out.println("\n-----------------------------------------------------------------");
        System.out.printf("  Completed %d scenarios | Persisted audit records: %d%n",
                scenarios.size(), auditCount);
        System.out.println("=================================================================");
        log.info("Sample evaluation completed successfully: scenarios={}, auditRecords={}",
                scenarios.size(), auditCount);

        int exitCode = SpringApplication.exit(context, () -> 0);
        System.exit(exitCode);
    }

    public record SampleScenario(
            BondRequest bond,
            BigDecimal marketYield,
            String snapshotId
    ) {
    }
}
