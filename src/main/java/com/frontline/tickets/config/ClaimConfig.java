package com.frontline.tickets.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ClaimConfig {

    // Injected rather than calling Instant.now() directly, so tests can control time.
    @Bean
    public Clock clock() { return Clock.systemUTC(); }
}
