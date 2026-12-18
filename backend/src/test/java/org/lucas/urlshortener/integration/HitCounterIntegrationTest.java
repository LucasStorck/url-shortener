package org.lucas.urlshortener.integration;

import org.junit.jupiter.api.Test;
import org.lucas.urlshortener.model.ShortUrl;
import org.lucas.urlshortener.service.HitCounter;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class HitCounterIntegrationTest extends AbstractIntegrationTest {

  @Autowired
  HitCounter hitCounter;

  private ShortUrl save(String code) {
    ShortUrl url = new ShortUrl();
    url.setCode(code);
    url.setTargetUrl("https://example.com");
    return repository.saveAndFlush(url);
  }

  @Test
  void registerHit_incrementsAtomicallyInPostgres() {
    save("reg1234");

    repository.registerHit("reg1234", Instant.now());
    repository.registerHit("reg1234", Instant.now());

    ShortUrl url = repository.findByCode("reg1234").orElseThrow();
    assertThat(url.getHits()).isEqualTo(2);
    assertThat(url.getLastAccessedAt()).isNotNull();
  }

  @Test
  void flush_appliesTheAccumulatedDeltaPerCode() {
    save("aaa1111");
    save("bbb2222");

    hitCounter.record("aaa1111");
    hitCounter.record("aaa1111");
    hitCounter.record("bbb2222");
    hitCounter.flush();

    assertThat(repository.findByCode("aaa1111").orElseThrow().getHits()).isEqualTo(2);
    assertThat(repository.findByCode("bbb2222").orElseThrow().getHits()).isEqualTo(1);
  }

  @Test
  void flush_addsToWhatIsAlreadyInTheDatabase() {
    ShortUrl url = save("ccc3333");
    repository.addHits(url.getCode(), 10, Instant.now());

    hitCounter.record("ccc3333");
    hitCounter.flush();

    assertThat(repository.findByCode("ccc3333").orElseThrow().getHits()).isEqualTo(11);
  }

  @Test
  void flush_resumesAnInterruptedBatchWithoutLosingNewHits() {
    save("ddd4444");
    // a previous flush died after the RENAME: 5 hits are stuck in hits:flushing, 2 new ones in hits:pending
    redis.opsForHash().put("hits:flushing", "ddd4444", "5");
    redis.opsForHash().put("hits:pending", "ddd4444", "2");

    hitCounter.flush();
    assertThat(repository.findByCode("ddd4444").orElseThrow().getHits()).isEqualTo(5);
    assertThat(redis.hasKey("hits:flushing")).isFalse();
    assertThat(redis.hasKey("hits:pending")).isTrue();

    hitCounter.flush();
    assertThat(repository.findByCode("ddd4444").orElseThrow().getHits()).isEqualTo(7);
    assertThat(redis.hasKey("hits:pending")).isFalse();
  }

  @Test
  void flush_dropsHitsOfACodeThatNoLongerExists() {
    hitCounter.record("gone999");

    hitCounter.flush();

    assertThat(redis.hasKey("hits:pending")).isFalse();
    assertThat(redis.hasKey("hits:flushing")).isFalse();
  }
}
