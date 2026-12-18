package org.lucas.urlshortener.config;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

import java.time.Duration;

@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfig {

  private static final Duration REDIS_TIMEOUT = Duration.ofMillis(200);

  // Bucket4j needs its own Lettuce client: the one inside Spring's connection factory is not exposed.
  // DataRedisConnectionDetails keeps host/port in sync with spring-boot-docker-compose.
  @Bean(destroyMethod = "shutdown")
  public RedisClient bucketRedisClient(DataRedisConnectionDetails details) {
    DataRedisConnectionDetails.Standalone standalone = details.getStandalone();
    RedisURI.Builder uri = RedisURI.builder()
      .withHost(standalone.getHost())
      .withPort(standalone.getPort())
      .withDatabase(standalone.getDatabase())
      .withTimeout(REDIS_TIMEOUT);
    if (details.getPassword() != null) {
      uri.withAuthentication(details.getUsername(), details.getPassword());
    }
    return RedisClient.create(uri.build());
  }

  // @Lazy: connecting here is eager, and the app must still start (and keep serving) with Redis down.
  // The connection is made on the first request; RateLimiter treats a failure as "allow".
  @Bean
  @Lazy
  public ProxyManager<String> rateLimitProxyManager(RedisClient bucketRedisClient) {
    var connection = bucketRedisClient.connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE));
    return Bucket4jLettuce.casBasedBuilder(connection)
      // idle buckets are full again after the refill period, so Redis can drop them
      .expirationAfterWrite(ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofMinutes(2)))
      .build();
  }
}
