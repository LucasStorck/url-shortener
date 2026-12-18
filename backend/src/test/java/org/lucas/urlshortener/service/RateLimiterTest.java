package org.lucas.urlshortener.service;

import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.lucas.urlshortener.config.RateLimitProperties;
import org.lucas.urlshortener.exception.RateLimitExceededException;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimiterTest {

  @Mock
  ObjectProvider<ProxyManager<String>> provider;
  @Mock
  ProxyManager<String> proxyManager;
  @Mock
  BucketProxy bucket;

  MeterRegistry meterRegistry = new SimpleMeterRegistry();
  RateLimiter rateLimiter;

  @BeforeEach
  void setUp() {
    var properties = new RateLimitProperties(
      new RateLimitProperties.Limit(10, Duration.ofMinutes(1)),
      new RateLimitProperties.Limit(120, Duration.ofMinutes(1)));
    rateLimiter = new RateLimiter(provider, properties, meterRegistry);
  }

  @Test
  void allowsWhenTheBucketHasTokens() {
    when(provider.getObject()).thenReturn(proxyManager);
    when(proxyManager.getProxy(eq("rl:create:1.1.1.1"), any())).thenReturn(bucket);
    when(bucket.tryConsumeAndReturnRemaining(1)).thenReturn(ConsumptionProbe.consumed(9, 0));

    assertThatCode(() -> rateLimiter.check(RateLimitRoute.CREATE, "1.1.1.1")).doesNotThrowAnyException();
    assertThat(meterRegistry.find("urls.rate.limited").counter()).isNull();
  }

  @Test
  void rejectsWithRetryAfterAndCountsPerRoute() {
    long fortySeconds = TimeUnit.SECONDS.toNanos(40);
    when(provider.getObject()).thenReturn(proxyManager);
    when(proxyManager.getProxy(eq("rl:redirect:1.1.1.1"), any())).thenReturn(bucket);
    when(bucket.tryConsumeAndReturnRemaining(1)).thenReturn(ConsumptionProbe.rejected(0, fortySeconds, fortySeconds));

    assertThatThrownBy(() -> rateLimiter.check(RateLimitRoute.REDIRECT, "1.1.1.1"))
      .isInstanceOfSatisfying(RateLimitExceededException.class,
        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(41));
    assertThat(meterRegistry.counter("urls.rate.limited", "route", "redirect").count()).isEqualTo(1);
  }

  @Test
  @SuppressWarnings("unchecked")
  void usesTheConfiguredLimitPerRoute() {
    when(provider.getObject()).thenReturn(proxyManager);
    when(proxyManager.getProxy(any(), any())).thenReturn(bucket);
    when(bucket.tryConsumeAndReturnRemaining(1)).thenReturn(ConsumptionProbe.consumed(0, 0));

    rateLimiter.check(RateLimitRoute.CREATE, "1.1.1.1");

    var captor = org.mockito.ArgumentCaptor.forClass(Supplier.class);
    verify(proxyManager).getProxy(any(), captor.capture());
    var configuration = (BucketConfiguration) captor.getValue().get();
    assertThat(configuration.getBandwidths()[0].getCapacity()).isEqualTo(10);
  }

  @Test
  void failsOpenWhenRedisIsDown() {
    when(provider.getObject()).thenThrow(new IllegalStateException("Redis down"));

    assertThatCode(() -> rateLimiter.check(RateLimitRoute.CREATE, "1.1.1.1")).doesNotThrowAnyException();
    assertThat(meterRegistry.counter("urls.rate.limiter.errors").count()).isEqualTo(1);
  }
}
