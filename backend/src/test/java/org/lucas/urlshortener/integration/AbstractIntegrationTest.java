package org.lucas.urlshortener.integration;

import org.junit.jupiter.api.BeforeEach;
import org.lucas.urlshortener.repository.ShortUrlRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

// Real Postgres and Redis, shared by every subclass: the containers start once per JVM (static block)
// and the Spring context is cached because all subclasses use the same configuration.
@SpringBootTest(properties = "app.hits.flush-interval=PT1H") // flush by hand in the tests, not by the scheduler
public abstract class AbstractIntegrationTest {

  @ServiceConnection
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15");

  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

  static {
    POSTGRES.start();
    REDIS.start();
  }

  @Autowired
  protected ShortUrlRepository repository;

  @Autowired
  protected StringRedisTemplate redis;

  @BeforeEach
  void cleanState() {
    repository.deleteAll();
    redis.getRequiredConnectionFactory().getConnection().serverCommands().flushAll();
  }
}
