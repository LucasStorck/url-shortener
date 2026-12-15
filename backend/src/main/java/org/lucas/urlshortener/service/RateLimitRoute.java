package org.lucas.urlshortener.service;

public enum RateLimitRoute {
  CREATE("create"),
  REDIRECT("redirect");

  private final String tag;

  RateLimitRoute(String tag) {
    this.tag = tag;
  }

  public String tag() {
    return tag;
  }
}
