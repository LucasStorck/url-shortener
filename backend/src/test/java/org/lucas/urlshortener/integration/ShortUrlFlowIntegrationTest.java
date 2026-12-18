package org.lucas.urlshortener.integration;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.lucas.urlshortener.model.ShortUrl;
import org.lucas.urlshortener.service.HitCounter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class ShortUrlFlowIntegrationTest extends AbstractIntegrationTest {

  private static final String TARGET = "https://example.com/some/long/path";

  @Autowired
  MockMvc mockMvc;
  @Autowired
  HitCounter hitCounter;
  @Autowired
  MeterRegistry meterRegistry;
  @Autowired
  ObjectMapper objectMapper;

  // Each test uses its own client IP, so the per-IP rate limit never interferes
  private String create(String ip, String body) throws Exception {
    MvcResult result = mockMvc.perform(post("/api/urls")
        .with(request -> {
          request.setRemoteAddr(ip);
          return request;
        })
        .contentType(MediaType.APPLICATION_JSON)
        .content(body))
      .andExpect(status().isCreated())
      .andReturn();
    JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
    return json.get("code").asString();
  }

  private void redirect(String ip, String code) throws Exception {
    mockMvc.perform(get("/" + code).with(request -> {
        request.setRemoteAddr(ip);
        return request;
      }))
      .andExpect(status().isFound())
      .andExpect(header().string("Location", TARGET));
  }

  private double redirects(String result) {
    return meterRegistry.counter("urls.redirects", "result", result).count();
  }

  @Test
  void create_persistsTheUrlAndRedirectsToIt() throws Exception {
    String code = create("10.0.0.1", "{\"url\":\"" + TARGET + "\",\"expiresInDays\":7}");

    ShortUrl saved = repository.findByCode(code).orElseThrow();
    assertThat(saved.getTargetUrl()).isEqualTo(TARGET);
    assertThat(saved.getExpiresAt()).isAfter(Instant.now().plus(Duration.ofDays(6)));
    redirect("10.0.0.1", code);
  }

  @Test
  void firstRedirectIsAMissAndFillsTheCacheWithATtl() throws Exception {
    String code = create("10.0.0.2", "{\"url\":\"" + TARGET + "\"}");
    double misses = redirects("miss");

    redirect("10.0.0.2", code);

    assertThat(redirects("miss")).isEqualTo(misses + 1);
    assertThat(redis.opsForValue().get("short-url:" + code)).isEqualTo(TARGET);
    assertThat(redis.getExpire("short-url:" + code)).isBetween(1L, 3600L);
  }

  @Test
  void secondRedirectIsServedFromTheCache() throws Exception {
    String code = create("10.0.0.3", "{\"url\":\"" + TARGET + "\"}");
    redirect("10.0.0.3", code);
    double hits = redirects("hit");

    // the row is gone, so only the cache can answer: this is known problem 4 in CLAUDE.md
    repository.deleteAll();
    redirect("10.0.0.3", code);

    assertThat(redirects("hit")).isEqualTo(hits + 1);
  }

  @Test
  void hitsAreCountedInRedisAndWrittenToThePostgresOnFlush() throws Exception {
    String code = create("10.0.0.4", "{\"url\":\"" + TARGET + "\"}");

    redirect("10.0.0.4", code);
    redirect("10.0.0.4", code);
    redirect("10.0.0.4", code);

    assertThat(repository.findByCode(code).orElseThrow().getHits()).isZero();
    assertThat(redis.opsForHash().get("hits:pending", code)).isEqualTo("3");

    hitCounter.flush();

    ShortUrl flushed = repository.findByCode(code).orElseThrow();
    assertThat(flushed.getHits()).isEqualTo(3);
    assertThat(flushed.getLastAccessedAt()).isNotNull();
    assertThat(redis.hasKey("hits:pending")).isFalse();
    assertThat(redis.hasKey("hits:flushing")).isFalse();
  }

  @Test
  void unknownCodeReturns404AndIsNotCounted() throws Exception {
    mockMvc.perform(get("/nope123").with(request -> {
        request.setRemoteAddr("10.0.0.5");
        return request;
      }))
      .andExpect(status().isNotFound());

    assertThat(redis.hasKey("hits:pending")).isFalse();
  }

  @Test
  void expiredUrlReturns410AndIsNeitherCachedNorCounted() throws Exception {
    ShortUrl expired = new ShortUrl();
    expired.setCode("old1234");
    expired.setTargetUrl(TARGET);
    expired.setExpiresAt(Instant.now().minusSeconds(60));
    repository.saveAndFlush(expired);

    mockMvc.perform(get("/old1234").with(request -> {
        request.setRemoteAddr("10.0.0.6");
        return request;
      }))
      .andExpect(status().isGone());

    assertThat(redis.hasKey("short-url:old1234")).isFalse();
    assertThat(redis.hasKey("hits:pending")).isFalse();
  }

  @Test
  void invalidUrlReturns400WithTheFieldAndNothingIsSaved() throws Exception {
    mockMvc.perform(post("/api/urls")
        .with(request -> {
          request.setRemoteAddr("10.0.0.7");
          return request;
        })
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"url\":\"ftp://example.com\"}"))
      .andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.errors.url").exists());

    assertThat(repository.count()).isZero();
  }

  @Test
  void manyCreationsProduceDistinctCodes() throws Exception {
    java.util.Set<String> codes = new java.util.HashSet<>();
    for (int i = 0; i < 8; i++) {
      codes.add(create("10.0.1." + i, "{\"url\":\"" + TARGET + "/" + i + "\"}"));
    }

    assertThat(codes).hasSize(8);
    assertThat(repository.count()).isEqualTo(8);
  }
}
