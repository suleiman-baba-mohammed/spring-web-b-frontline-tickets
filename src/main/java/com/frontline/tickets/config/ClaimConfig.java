package com.frontline.tickets.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties(ClaimProperties.class)
public class ClaimConfig {

    // Injected rather than calling Instant.now() directly, so tests can control time.
    @Bean
    public Clock clock() { return Clock.systemUTC(); }
}
