package org.lucas.urlshortener.integration;

import org.junit.jupiter.api.Test;
import org.lucas.urlshortener.model.ShortUrl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Limits come from application.yaml: 10/min on POST /api/urls and 120/min on GET /{code}
@AutoConfigureMockMvc
class RateLimitIntegrationTest extends AbstractIntegrationTest {

  @Autowired
  MockMvc mockMvc;

  private static RequestPostProcessor from(String ip) {
    return request -> {
      request.setRemoteAddr(ip);
      return request;
    };
  }

  private int create(String ip) throws Exception {
    return mockMvc.perform(post("/api/urls").with(from(ip))
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"url\":\"https://example.com\"}"))
      .andReturn().getResponse().getStatus();
  }

  @Test
  void create_allowsTenPerMinuteThenAnswers429WithRetryAfter() throws Exception {
    for (int i = 0; i < 10; i++) {
      assertThat(create("192.0.2.1")).isEqualTo(201);
    }

    mockMvc.perform(post("/api/urls").with(from("192.0.2.1"))
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"url\":\"https://example.com\"}"))
      .andExpect(status().isTooManyRequests())
      .andExpect(header().exists("Retry-After"))
      .andExpect(jsonPath("$.status").value(429));
    assertThat(repository.count()).isEqualTo(10);
  }

  @Test
  void create_keepsAnIndependentBucketPerIp() throws Exception {
    for (int i = 0; i < 11; i++) {
      create("192.0.2.2");
    }

    assertThat(create("192.0.2.2")).isEqualTo(429);
    assertThat(create("192.0.2.3")).isEqualTo(201);
  }

  @Test
  void redirect_hasItsOwnBucketAndDoesNotConsumeTheCreateOne() throws Exception {
    ShortUrl url = new ShortUrl();
    url.setCode("rl12345");
    url.setTargetUrl("https://example.com");
    repository.saveAndFlush(url);

    // the bucket refills gradually (2 tokens/s), so the 121st request may still find a fresh token:
    // look for the first 429 instead of assuming it comes exactly at the 121st
    int allowed = 0;
    MockHttpServletResponse rejected = null;
    while (allowed < 200 && rejected == null) {
      MockHttpServletResponse response = mockMvc.perform(get("/rl12345").with(from("192.0.2.4")))
        .andReturn().getResponse();
      if (response.getStatus() == 429) {
        rejected = response;
      } else {
        assertThat(response.getStatus()).isEqualTo(302);
        allowed++;
      }
    }

    assertThat(rejected).isNotNull();
    assertThat(allowed).isBetween(120, 130);
    assertThat(rejected.getHeader("Retry-After")).isNotNull();
    assertThat(create("192.0.2.4")).isEqualTo(201);
  }
}
