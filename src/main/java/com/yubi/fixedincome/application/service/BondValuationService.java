package com.yubi.fixedincome.application.service;

import com.yubi.fixedincome.analytics.elasticity.DemandElasticityModel;
import com.yubi.fixedincome.analytics.elasticity.ElasticityResult;
import com.yubi.fixedincome.analytics.sensitivity.DurationConvexityCalculator;
import com.yubi.fixedincome.analytics.sensitivity.DurationConvexityResult;
import com.yubi.fixedincome.analytics.sensitivity.YieldShockAnalyzer;
import com.yubi.fixedincome.analytics.sensitivity.YieldShockScenario;
import com.yubi.fixedincome.analytics.yield.YieldSolveResult;
import com.yubi.fixedincome.analytics.yield.YieldToMaturitySolver;
import com.yubi.fixedincome.application.dto.AnalyticsRequest;
import com.yubi.fixedincome.application.dto.AnalyticsResponse;
import com.yubi.fixedincome.application.dto.CashFlowItemResponse;
import com.yubi.fixedincome.application.dto.CashFlowRequest;
import com.yubi.fixedincome.application.dto.CashFlowScheduleResponse;
import com.yubi.fixedincome.application.dto.PriceRequest;
import com.yubi.fixedincome.application.dto.PriceResponse;
import com.yubi.fixedincome.application.dto.SensitivityRequest;
import com.yubi.fixedincome.application.dto.SensitivityResponse;
import com.yubi.fixedincome.application.dto.YieldRequest;
import com.yubi.fixedincome.application.dto.YieldResponse;
import com.yubi.fixedincome.application.validation.BondMapper;
import com.yubi.fixedincome.domain.bond.Bond;
import com.yubi.fixedincome.domain.cashflow.CashFlow;
import com.yubi.fixedincome.domain.cashflow.CashFlowGenerator;
import com.yubi.fixedincome.domain.cashflow.CashFlowSchedule;
import com.yubi.fixedincome.domain.conventions.PrecisionPolicy;
import com.yubi.fixedincome.domain.market.MarketDataException;
import com.yubi.fixedincome.domain.market.MarketDataOrigin;
import com.yubi.fixedincome.domain.market.MarketDataSnapshot;
import com.yubi.fixedincome.domain.pricing.BondPriceResult;
import com.yubi.fixedincome.domain.pricing.BondPricingEngine;
import com.yubi.fixedincome.infrastructure.marketdata.MarketDataSnapshotProvider;
import com.yubi.fixedincome.infrastructure.persistence.ValuationAuditEntity;
import com.yubi.fixedincome.infrastructure.persistence.ValuationAuditRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class BondValuationService {

    private static final BigDecimal DEFAULT_BASELINE_QTY = new BigDecimal("1000000");
    private static final BigDecimal DEFAULT_ELASTICITY_COEFF = new BigDecimal("-1.50");
    private static final int DEFAULT_ELASTICITY_SHOCK_BPS = 25;
    private static final BigDecimal BPS_DIVISOR = BigDecimal.valueOf(10_000);

    private final CashFlowGenerator cashFlowGenerator;
    private final BondPricingEngine pricingEngine;
    private final DurationConvexityCalculator durationCalculator;
    private final YieldToMaturitySolver yieldSolver;
    private final YieldShockAnalyzer shockAnalyzer;
    private final DemandElasticityModel elasticityModel;
    private final MarketDataSnapshotProvider marketDataProvider;
    private final ValuationAuditRepository auditRepository;
    private final Duration maxMarketDataAge;

    public BondValuationService(
            MarketDataSnapshotProvider marketDataProvider,
            ValuationAuditRepository auditRepository,
            @Value("${yubi.market-data.max-age-seconds:3600}") long maxAgeSeconds) {
        this.cashFlowGenerator = new CashFlowGenerator();
        this.pricingEngine = new BondPricingEngine(cashFlowGenerator);
        this.durationCalculator = new DurationConvexityCalculator(cashFlowGenerator, pricingEngine);
        this.yieldSolver = new YieldToMaturitySolver(cashFlowGenerator, pricingEngine, durationCalculator);
        this.shockAnalyzer = new YieldShockAnalyzer(cashFlowGenerator, pricingEngine, durationCalculator);
        this.elasticityModel = new DemandElasticityModel();
        this.marketDataProvider = marketDataProvider;
        this.auditRepository = auditRepository;
        this.maxMarketDataAge = Duration.ofSeconds(maxAgeSeconds);
    }

    @Transactional
    public PriceResponse priceBond(PriceRequest request) {
        Bond bond = BondMapper.toDomain(request.bond());
        Instant evalTime = request.evaluationTimestamp() != null ? request.evaluationTimestamp() : Instant.now();

        BigDecimal yieldToUse;
        String snapshotId = request.snapshotId();
        Long snapshotVersion = request.snapshotVersion();
        MarketDataOrigin origin = null;

        if (request.marketYield() != null) {
            yieldToUse = request.marketYield();
        } else if (snapshotId != null && !snapshotId.isBlank()) {
            MarketDataSnapshot snapshot = marketDataProvider.getSnapshot(snapshotId, snapshotVersion);
            snapshot.verifyFreshness(evalTime, maxMarketDataAge);
            if (bond.getBondId() == null || bond.getBondId().isBlank()) {
                throw new MarketDataException("bondId is required when resolving yield from a market-data snapshot");
            }
            yieldToUse = snapshot.requireInstrumentYield(bond.getBondId());
            snapshotVersion = snapshot.getVersion();
            origin = snapshot.getOrigin();
        } else {
            throw new MarketDataException("Either marketYield or snapshotId must be provided");
        }

        BondPriceResult result = pricingEngine.price(bond, yieldToUse);

        auditRepository.save(new ValuationAuditEntity(
                bond.getBondId(),
                result.currency(),
                result.marketYield(),
                result.dirtyPrice(),
                result.accruedInterest(),
                result.cleanPrice(),
                snapshotId,
                snapshotVersion,
                evalTime
        ));

        return new PriceResponse(
                bond.getBondId(),
                result.dirtyPrice(),
                result.accruedInterest(),
                result.cleanPrice(),
                result.pvOfCoupons(),
                result.pvOfPrincipal(),
                result.marketYield(),
                result.currency(),
                result.futureCashFlowCount(),
                snapshotId,
                snapshotVersion,
                origin
        );
    }

    public YieldResponse solveYield(YieldRequest request) {
        Bond bond = BondMapper.toDomain(request.bond());
        BigDecimal tolerance = request.tolerance() != null ? request.tolerance() : YieldToMaturitySolver.DEFAULT_TOLERANCE;
        int maxIter = request.maxIterations() != null ? request.maxIterations() : YieldToMaturitySolver.DEFAULT_MAX_ITERATIONS;
        boolean useNewton = request.useSafeguardedNewton() == null || request.useSafeguardedNewton();

        YieldSolveResult result = request.cleanPrice()
                ? yieldSolver.solveFromCleanPrice(bond, request.targetPrice(), tolerance, maxIter, useNewton)
                : yieldSolver.solveFromDirtyPrice(bond, request.targetPrice(), tolerance, maxIter, useNewton);

        return new YieldResponse(
                bond.getBondId(),
                result.yieldToMaturity(),
                result.iterations(),
                result.residualPriceError(),
                result.methodUsed(),
                result.converged()
        );
    }

    public CashFlowScheduleResponse generateCashFlows(CashFlowRequest request) {
        Bond bond = BondMapper.toDomain(request.bond());
        CashFlowSchedule schedule = cashFlowGenerator.generate(bond);
        BigDecimal accrued = pricingEngine.calculateAccruedInterest(bond, schedule);

        return new CashFlowScheduleResponse(
                bond.getBondId(),
                schedule.settlementDate(),
                schedule.allCashFlows().size(),
                schedule.futureCashFlows().size(),
                accrued,
                schedule.allCashFlows().stream().map(this::toItem).toList(),
                schedule.futureCashFlows().stream().map(this::toItem).toList()
        );
    }

    public SensitivityResponse computeSensitivity(SensitivityRequest request) {
        Bond bond = BondMapper.toDomain(request.bond());
        CashFlowSchedule schedule = cashFlowGenerator.generate(bond);
        DurationConvexityResult risk = durationCalculator.calculate(bond, request.marketYield(), schedule);
        List<YieldShockScenario> scenarios = shockAnalyzer.analyze(bond, request.marketYield(), request.shocksBps());

        return new SensitivityResponse(bond.getBondId(), risk, scenarios);
    }

    public AnalyticsResponse computeAnalytics(AnalyticsRequest request) {
        Bond bond = BondMapper.toDomain(request.bond());
        CashFlowSchedule schedule = cashFlowGenerator.generate(bond);
        BondPriceResult valuation = pricingEngine.price(bond, request.marketYield(), schedule);
        DurationConvexityResult risk = durationCalculator.calculate(bond, request.marketYield(), schedule);
        List<YieldShockScenario> scenarios = shockAnalyzer.analyze(bond, request.marketYield(), request.shocksBps());

        int shockBps = request.elasticityShockBps() != null ? request.elasticityShockBps() : DEFAULT_ELASTICITY_SHOCK_BPS;
        BigDecimal shockedYield = request.marketYield().add(
                BigDecimal.valueOf(shockBps).divide(BPS_DIVISOR, PrecisionPolicy.INTERMEDIATE_MC),
                PrecisionPolicy.INTERMEDIATE_MC);
        BondPriceResult shockedValuation = pricingEngine.price(bond, shockedYield, schedule);

        BigDecimal baseQty = request.baselineQuantity() != null ? request.baselineQuantity() : DEFAULT_BASELINE_QTY;
        BigDecimal coeff = request.elasticityCoefficient() != null ? request.elasticityCoefficient() : DEFAULT_ELASTICITY_COEFF;

        ElasticityResult elasticity = elasticityModel.evaluate(
                valuation.dirtyPrice(),
                shockedValuation.dirtyPrice(),
                baseQty,
                coeff,
                risk.modifiedDuration()
        );

        return new AnalyticsResponse(bond.getBondId(), valuation, risk, scenarios, elasticity);
    }

    private CashFlowItemResponse toItem(CashFlow cf) {
        return new CashFlowItemResponse(
                cf.periodNumber(),
                cf.accrualStartDate(),
                cf.accrualEndDate(),
                cf.paymentDate(),
                cf.dayCountFraction().setScale(PrecisionPolicy.RATE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                cf.couponAmount().setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                cf.principalAmount().setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                cf.totalAmount().setScale(PrecisionPolicy.PRICE_SCALE, PrecisionPolicy.ROUNDING_MODE),
                cf.stub()
        );
    }
}
