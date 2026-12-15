package org.lucas.urlshortener.service;

import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.micrometer.core.instrument.MeterRegistry;
import org.lucas.urlshortener.config.RateLimitProperties;
import org.lucas.urlshortener.exception.RateLimitExceededException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Component
public class RateLimiter {

  private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

  private final ObjectProvider<ProxyManager<String>> proxyManager;
  private final MeterRegistry meterRegistry;
  private final Map<RateLimitRoute, BucketConfiguration> configurations = new EnumMap<>(RateLimitRoute.class);

  public RateLimiter(ObjectProvider<ProxyManager<String>> proxyManager, RateLimitProperties properties, MeterRegistry meterRegistry) {
    this.proxyManager = proxyManager;
    this.meterRegistry = meterRegistry;
    configurations.put(RateLimitRoute.CREATE, configuration(properties.create()));
    configurations.put(RateLimitRoute.REDIRECT, configuration(properties.redirect()));
  }

  private static BucketConfiguration configuration(RateLimitProperties.Limit limit) {
    return BucketConfiguration.builder()
      .addLimit(l -> l.capacity(limit.capacity()).refillGreedy(limit.capacity(), limit.period()))
      .build();
  }

  public void check(RateLimitRoute route, String clientIp) {
    ConsumptionProbe probe;
    try {
      probe = proxyManager.getObject()
        .getProxy("rl:" + route.tag() + ":" + clientIp, () -> configurations.get(route))
        .tryConsumeAndReturnRemaining(1);
    } catch (RuntimeException e) {
      // Redis is optional here, like in the cache: better to serve than to block everyone
      meterRegistry.counter("urls.rate.limiter.errors").increment();
      log.warn("Rate limiter unavailable, allowing the request: {}", e.getMessage());
      return;
    }
    if (!probe.isConsumed()) {
      meterRegistry.counter("urls.rate.limited", "route", route.tag()).increment();
      long retryAfter = TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1;
      throw new RateLimitExceededException(retryAfter);
    }
  }
}
