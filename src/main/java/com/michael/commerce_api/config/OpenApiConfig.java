package com.michael.commerce.config;

@Configuration
@OpenAPIDefinition(info = @Info(
        title = "Commerce & Wallet API",
        version = "1.0",
        description = "E-commerce API with JWT authentication, products, orders, and a wallet "
                + "with idempotent payments."))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP,
        scheme = "bearer", bearerFormat = "JWT")
public class OpenApiConfig {

    static {
        // keep the logged-in user parameter out of the documented request
        SpringDocUtils.getConfig().addAnnotationsToIgnore(AuthenticationPrincipal.class);
    }
}