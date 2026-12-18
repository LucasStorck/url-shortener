package org.lucas.urlshortener;

import org.junit.jupiter.api.Test;
import org.lucas.urlshortener.integration.AbstractIntegrationTest;

// Full context against real Postgres and Redis: Liquibase runs the migrations and Hibernate validates the schema
class UrlShortenerApplicationTests extends AbstractIntegrationTest {

  @Test
  void contextLoads() {
  }

}
