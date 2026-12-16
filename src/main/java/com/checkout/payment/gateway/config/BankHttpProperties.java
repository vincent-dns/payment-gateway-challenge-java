package com.checkout.payment.gateway.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Validates bank HTTP settings at startup. Timeouts must be at least one
 * millisecond because a zero timeout can disable the client's wait limit.
 */
@Validated
@ConfigurationProperties("bank.http")
public record BankHttpProperties(
    @NotNull
    @DurationMin(millis = 1)
    Duration connectTimeout,

    @NotNull
    @DurationMin(millis = 1)
    Duration readTimeout,

    @NotNull
    @DurationMin(millis = 1)
    Duration connectionRequestTimeout,

    @Positive
    int maxConnections,

    @Positive
    int maxConnectionsPerRoute) {
}
