package com.frontline.tickets.config;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Business limits for claims, set under {@code frontline.claims} in application.properties.
 *
 * @param maxQuantity most tickets one claim may take
 */
@Validated
@ConfigurationProperties("frontline.claims")
public record ClaimProperties(@Min(1) @DefaultValue("100") int maxQuantity) {
}
