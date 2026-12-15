package org.lucas.urlshortener.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.lucas.urlshortener.exception.RateLimitExceededException;
import org.lucas.urlshortener.service.RateLimitRoute;
import org.lucas.urlshortener.service.RateLimiter;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RateLimitInterceptorTest {

  @Mock
  RateLimiter rateLimiter;

  @InjectMocks
  RateLimitInterceptor interceptor;

  private static MockHttpServletRequest request(String method, String uri) {
    MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
    request.setRemoteAddr("203.0.113.7");
    return request;
  }

  @Test
  void post_usesTheCreateBucket() {
    boolean proceed = interceptor.preHandle(request("POST", "/api/urls"), new MockHttpServletResponse(), new Object());

    assertThat(proceed).isTrue();
    verify(rateLimiter).check(RateLimitRoute.CREATE, "203.0.113.7");
  }

  @Test
  void get_usesTheRedirectBucket() {
    interceptor.preHandle(request("GET", "/abc1234"), new MockHttpServletResponse(), new Object());

    verify(rateLimiter).check(RateLimitRoute.REDIRECT, "203.0.113.7");
  }

  @Test
  void ignoresForwardedForHeader() {
    MockHttpServletRequest request = request("GET", "/abc1234");
    request.addHeader("X-Forwarded-For", "1.2.3.4");

    interceptor.preHandle(request, new MockHttpServletResponse(), new Object());

    verify(rateLimiter).check(RateLimitRoute.REDIRECT, "203.0.113.7");
  }

  @Test
  void propagatesTheRateLimitException() {
    doThrow(new RateLimitExceededException(10)).when(rateLimiter).check(RateLimitRoute.CREATE, "203.0.113.7");

    assertThatThrownBy(() -> interceptor.preHandle(request("POST", "/api/urls"), new MockHttpServletResponse(), new Object()))
      .isInstanceOf(RateLimitExceededException.class);
  }
}
