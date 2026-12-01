package com.digitalbank.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    OpenAPI digitalBankOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Digital Bank API")
                .version("v1")
                .description("Accounts, transfers between accounts and account statements."));
    }
}
