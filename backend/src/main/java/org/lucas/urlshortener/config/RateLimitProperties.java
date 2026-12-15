package org.lucas.urlshortener.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(Limit create, Limit redirect) {

  public record Limit(long capacity, Duration period) {
  }
}
