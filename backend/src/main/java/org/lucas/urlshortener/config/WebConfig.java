package org.lucas.urlshortener.config;

import org.lucas.urlshortener.service.RateLimiter;
import org.lucas.urlshortener.web.RateLimitInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

  private final RateLimiter rateLimiter;

  public WebConfig(RateLimiter rateLimiter) {
    this.rateLimiter = rateLimiter;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    // "/{code}" also matches single-segment paths that are not short links
    registry.addInterceptor(new RateLimitInterceptor(rateLimiter))
      .addPathPatterns("/api/urls", "/{code}")
      .excludePathPatterns("/swagger-ui.html", "/favicon.ico", "/error");
  }
}
