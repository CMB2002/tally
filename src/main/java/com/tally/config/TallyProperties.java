package com.tally.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Type-safe, validated application settings. The app refuses to start if any are invalid. */
@Validated
@ConfigurationProperties(prefix = "tally")
public record TallyProperties(@Valid @NotNull Security security, @Valid @NotNull Outbox outbox) {

    /**
     * @param jwtSecret HMAC-SHA256 signing key for access tokens; at least 256 bits
     * @param tokenEndpointEnabled exposes POST /api/v1/auth/token backed by {@code users}; disable when an IdP issues tokens
     */
    public record Security(
            @NotBlank @Size(min = 32, message = "must be at least 32 characters (256 bits)") String jwtSecret,
            @NotBlank @DefaultValue("tally") String issuer,
            @NotNull @DefaultValue("PT15M") Duration tokenTtl,
            @DefaultValue("false") boolean tokenEndpointEnabled,
            @Valid @DefaultValue({}) List<User> users) {}

    public record User(@NotBlank String username, @NotBlank String password, @NotEmpty List<String> roles) {}

    public record Outbox(
            @DefaultValue("true") boolean relayEnabled,
            @NotNull @DefaultValue("PT1S") Duration pollInterval,
            @Min(1) @DefaultValue("100") int batchSize,
            @Min(1) @DefaultValue("10") int maxAttempts) {}
}
