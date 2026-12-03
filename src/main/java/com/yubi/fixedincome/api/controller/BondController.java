package com.yubi.fixedincome.api.controller;

import com.yubi.fixedincome.application.dto.AnalyticsRequest;
import com.yubi.fixedincome.application.dto.AnalyticsResponse;
import com.yubi.fixedincome.application.dto.CashFlowRequest;
import com.yubi.fixedincome.application.dto.CashFlowScheduleResponse;
import com.yubi.fixedincome.application.dto.HealthResponse;
import com.yubi.fixedincome.application.dto.PriceRequest;
import com.yubi.fixedincome.application.dto.PriceResponse;
import com.yubi.fixedincome.application.dto.SensitivityRequest;
import com.yubi.fixedincome.application.dto.SensitivityResponse;
import com.yubi.fixedincome.application.dto.YieldRequest;
import com.yubi.fixedincome.application.dto.YieldResponse;
import com.yubi.fixedincome.application.service.BondValuationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Fixed Income Pricing API", description = "Deterministic bond pricing, YTM solving, cash-flow generation, sensitivity, and demand elasticity")
public class BondController {

    private final BondValuationService valuationService;

    public BondController(BondValuationService valuationService) {
        this.valuationService = valuationService;
    }

    @PostMapping("/bonds/price")
    @Operation(summary = "Price a bond (dirty, accrued, clean) given yield or market-data snapshot")
    public ResponseEntity<PriceResponse> priceBond(@Valid @RequestBody PriceRequest request) {
        return ResponseEntity.ok(valuationService.priceBond(request));
    }

    @PostMapping("/bonds/yield")
    @Operation(summary = "Solve Yield-to-Maturity from a target clean or dirty price")
    public ResponseEntity<YieldResponse> solveYield(@Valid @RequestBody YieldRequest request) {
        return ResponseEntity.ok(valuationService.solveYield(request));
    }

    @PostMapping("/bonds/cashflows")
    @Operation(summary = "Generate dynamic coupon and principal cash-flow schedule")
    public ResponseEntity<CashFlowScheduleResponse> generateCashFlows(@Valid @RequestBody CashFlowRequest request) {
        return ResponseEntity.ok(valuationService.generateCashFlows(request));
    }

    @PostMapping("/bonds/sensitivity")
    @Operation(summary = "Compute Macaulay/Modified duration, convexity, DV01, and yield shock scenarios")
    public ResponseEntity<SensitivityResponse> computeSensitivity(@Valid @RequestBody SensitivityRequest request) {
        return ResponseEntity.ok(valuationService.computeSensitivity(request));
    }

    @PostMapping("/bonds/analytics")
    @Operation(summary = "Compute full valuation, duration/convexity, yield shocks, and demand elasticity")
    public ResponseEntity<AnalyticsResponse> computeAnalytics(@Valid @RequestBody AnalyticsRequest request) {
        return ResponseEntity.ok(valuationService.computeAnalytics(request));
    }

    @GetMapping("/health")
    @Operation(summary = "Service health check")
    public ResponseEntity<HealthResponse> health() {
        return ResponseEntity.ok(new HealthResponse(
                "UP",
                "Yubi Fixed Income Engine",
                "1.0.0",
                Instant.now()
        ));
    }
}
