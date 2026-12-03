package com.yubi.fixedincome.api.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI fixedIncomeOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Yubi Fixed Income Engine API")
                        .version("1.0.0")
                        .description("Deterministic, BigDecimal-precision bond pricing, YTM solver, "
                                + "cash-flow schedule generator, duration/convexity, and demand elasticity API."));
    }
}
