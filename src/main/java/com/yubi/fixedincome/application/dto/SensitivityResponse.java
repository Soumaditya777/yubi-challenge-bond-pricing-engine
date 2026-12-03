package com.yubi.fixedincome.application.dto;

import com.yubi.fixedincome.analytics.sensitivity.DurationConvexityResult;
import com.yubi.fixedincome.analytics.sensitivity.YieldShockScenario;

import java.util.List;

public record SensitivityResponse(
        String bondId,
        DurationConvexityResult riskMetrics,
        List<YieldShockScenario> shockScenarios
) {
}
