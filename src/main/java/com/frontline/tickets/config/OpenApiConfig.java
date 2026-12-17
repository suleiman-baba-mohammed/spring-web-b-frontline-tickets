package com.frontline.tickets.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(
        title = "Frontline Tickets API",
        version = "1.0.0",
        description = "Events, their ticket types, and ticket claims. Claiming is retry-safe: send an "
                + "Idempotency-Key header, and a retry with the same key returns the original claim instead "
                + "of issuing tickets twice. Prices are in Ghana cedis (GHS). Every error the API raises itself "
                + "has the same body shape; 409 and 422 also carry a code saying which rule was broken."))
public class OpenApiConfig {
}
