package com.frontline.tickets.config;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * @param inProgressTimeout how long a key may stay reserved without making a claim before it is freed
 */
@Validated
@ConfigurationProperties("frontline.idempotency")
public record IdempotencyProperties(@NotNull @DefaultValue("1m") Duration inProgressTimeout) {
}
