package com.yubi.fixedincome.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class BondControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String SAMPLE_BOND_JSON = """
            {
              "bondId": "IN-GSEC-2034",
              "faceValue": 1000.00,
              "couponRate": 0.0718,
              "issueDate": "2024-01-15",
              "settlementDate": "2024-09-10",
              "maturityDate": "2034-01-15",
              "couponFrequency": "SEMIANNUAL",
              "dayCountConvention": "ACT_ACT_ICMA",
              "compoundingConvention": "PERIODIC",
              "currency": "INR",
              "principalRepaymentStructure": "BULLET",
              "businessDayConvention": "NONE",
              "endOfMonth": false
            }
            """;

    @Test
    void healthEndpointReturnsUp() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void allBondEndpointsWorkEndToEnd() throws Exception {
        mockMvc.perform(post("/api/v1/bonds/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bond\":" + SAMPLE_BOND_JSON + ",\"snapshotId\":\"SIM-EOD-DEFAULT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.marketDataOrigin").value("SIMULATED"))
                .andExpect(jsonPath("$.dirtyPrice").isNumber())
                .andExpect(jsonPath("$.cleanPrice").isNumber());

        mockMvc.perform(post("/api/v1/bonds/yield")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bond\":" + SAMPLE_BOND_JSON + ",\"targetPrice\":1015.48576041,\"cleanPrice\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.converged").value(true))
                .andExpect(jsonPath("$.yieldToMaturity").isNumber());

        mockMvc.perform(post("/api/v1/bonds/cashflows")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bond\":" + SAMPLE_BOND_JSON + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPeriods").value(20))
                .andExpect(jsonPath("$.futurePeriods").value(19));

        mockMvc.perform(post("/api/v1/bonds/sensitivity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bond\":" + SAMPLE_BOND_JSON + ",\"marketYield\":0.0695}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.riskMetrics.macaulayDuration").isNumber())
                .andExpect(jsonPath("$.shockScenarios").isArray());

        mockMvc.perform(post("/api/v1/bonds/analytics")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bond\":" + SAMPLE_BOND_JSON + ",\"marketYield\":0.0695}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valuation.dirtyPrice").isNumber())
                .andExpect(jsonPath("$.demandElasticity.arcElasticity").isNumber());
    }

    @Test
    void invalidInputReturnsStructured400Error() throws Exception {
        String invalidPayload = """
                {
                  "bond": {
                    "faceValue": -100,
                    "couponRate": 0.05,
                    "issueDate": "2024-01-15",
                    "settlementDate": "2024-09-10",
                    "maturityDate": "2034-01-15",
                    "couponFrequency": "SEMIANNUAL",
                    "dayCountConvention": "ACT_ACT_ICMA",
                    "currency": "INVALID"
                  },
                  "marketYield": 0.05
                }
                """;

        mockMvc.perform(post("/api/v1/bonds/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors").isMap());
    }
}
