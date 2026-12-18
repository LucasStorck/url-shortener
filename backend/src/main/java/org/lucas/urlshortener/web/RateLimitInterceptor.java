package org.lucas.urlshortener.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.lucas.urlshortener.service.RateLimitRoute;
import org.lucas.urlshortener.service.RateLimiter;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.HandlerInterceptor;

public class RateLimitInterceptor implements HandlerInterceptor {

  private final RateLimiter rateLimiter;

  public RateLimitInterceptor(RateLimiter rateLimiter) {
    this.rateLimiter = rateLimiter;
  }

  @Override
  public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
    RateLimitRoute route = HttpMethod.POST.matches(request.getMethod())
      ? RateLimitRoute.CREATE
      : RateLimitRoute.REDIRECT;
    // getRemoteAddr, not X-Forwarded-For: a client-supplied header would let anyone dodge the limit.
    // Behind a trusted proxy, enable server.forward-headers-strategy so this returns the real IP.
    rateLimiter.check(route, request.getRemoteAddr());
    return true;
  }
}
