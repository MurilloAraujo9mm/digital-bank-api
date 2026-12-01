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
                .description("""
                        Accounts, transfers between accounts and account statements.
                        Sample accounts are preloaded with the ids \
                        `11111111-1111-1111-1111-111111111111` to `55555555-5555-5555-5555-555555555555`.
                        """));
    }
}
