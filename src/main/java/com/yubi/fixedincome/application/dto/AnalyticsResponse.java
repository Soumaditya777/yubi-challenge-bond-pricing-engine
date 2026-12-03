package com.yubi.fixedincome.application.dto;

import com.yubi.fixedincome.analytics.elasticity.ElasticityResult;
import com.yubi.fixedincome.analytics.sensitivity.DurationConvexityResult;
import com.yubi.fixedincome.analytics.sensitivity.YieldShockScenario;
import com.yubi.fixedincome.domain.pricing.BondPriceResult;

import java.util.List;

public record AnalyticsResponse(
        String bondId,
        BondPriceResult valuation,
        DurationConvexityResult riskMetrics,
        List<YieldShockScenario> shockScenarios,
        ElasticityResult demandElasticity
) {
}
