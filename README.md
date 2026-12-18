# URL Shortener

A URL shortener with click metrics, built with Java and Spring Boot, with a small React frontend.

## Features

- Create a short link for any http(s) URL, with an optional expiration
- Redirect (`302`) from the short code to the original URL
- Click count and last access time per link. Clicks are counted asynchronously: each redirect increments a counter in Redis and a scheduled job writes the totals to PostgreSQL in batches (it falls back to a direct database write if Redis is down)
- Redirect lookups cached in Redis (cache-aside, TTL capped by the link's expiration); if Redis is down, the app falls back to the database
- Rate limiting per client IP with Bucket4j on Redis: 10 creations and 120 redirects per minute by default, answering `429` with a `Retry-After` header. If Redis is down, requests are allowed
- Input validation: only http(s) URLs with a host are accepted; errors come back as `ProblemDetail` with the failing fields
- Observability: Spring Actuator and Micrometer metrics scraped by Prometheus, with a provisioned Grafana dashboard
- Interactive API docs with Swagger UI
- One-screen frontend (React, Tailwind, neobrutalism.dev components) to shorten a URL and copy the link

## Stack

- **Backend:** Java 25, Spring Boot 4.1.1, Maven, PostgreSQL 15 with Liquibase migrations, Redis 7, Bucket4j, Micrometer
- **Frontend:** React 19, TypeScript, Vite, Tailwind CSS, [neobrutalism.dev](https://www.neobrutalism.dev/) components
- **Infrastructure:** Docker Compose (PostgreSQL, Redis, Prometheus, Grafana)
- **Tests:** JUnit 5, Mockito, Testcontainers (backend); Vitest and React Testing Library (frontend)
- **CI:** GitHub Actions runs the backend and frontend jobs on every push and pull request to `main`

## Project layout

```
backend/    Spring Boot application (pom.xml, mvnw, src/)
frontend/   React app (Vite)
compose.yaml, prometheus.yml, grafana/   shared infrastructure
```

## Running locally

Requirements: JDK 25, Docker and Node.js 22 or newer.

Backend:

```bash
cd backend && ./mvnw spring-boot:run
```

Spring Boot starts PostgreSQL, Redis, Prometheus and Grafana from `compose.yaml` automatically and configures the connections. The API listens on `http://localhost:8080`. If you run it from an IDE, set the working directory of the run configuration to `backend/`.

Frontend (the backend must be running):

```bash
cd frontend && npm install && npm run dev
```

The app is served on `http://localhost:5173` and proxies `/api` to the backend. The short link it shows uses the port of the page you are on, so open short links on port `8080`.

| Service | URL |
|---------|-----|
| API | `http://localhost:8080` |
| Swagger UI | `http://localhost:8080/swagger-ui.html` |
| Frontend (dev) | `http://localhost:5173` |
| Prometheus | `http://localhost:9090` |
| Grafana | `http://localhost:3000` (login `admin` / `admin`) |

## Tests

```bash
cd backend && ./mvnw test      # Docker must be running: integration tests start PostgreSQL and Redis
cd frontend && npm test
```

## API

Create a short URL:

```bash
curl -X POST http://localhost:8080/api/urls \
  -H "Content-Type: application/json" \
  -d '{"url": "https://example.com", "expiresInDays": 7}'
```

```json
{
  "code": "U0IqpKj",
  "shortUrl": "http://localhost:8080/U0IqpKj",
  "targetUrl": "https://example.com",
  "expiresAt": "2026-10-20T14:19:54Z"
}
```

`expiresInDays` is optional (1 to 3650).

Follow a short URL:

```bash
curl -i http://localhost:8080/U0IqpKj
```

| Status | Meaning |
|--------|---------|
| 201    | Short URL created |
| 302    | Redirect to the original URL |
| 400    | Invalid request |
| 404    | Code not found |
| 410    | Short URL expired |
| 429    | Too many requests; see the `Retry-After` header |

Swagger UI follows redirects automatically, so use `curl` or the browser to check the `302`.

## Configuration

| Property | Default | Meaning |
|----------|---------|---------|
| `app.rate-limit.create.capacity` / `.period` | `10` / `1m` | Creations per IP |
| `app.rate-limit.redirect.capacity` / `.period` | `120` / `1m` | Redirects per IP |
| `app.hits.flush-interval` | `PT10S` | How often click counts are written to PostgreSQL |

Behind a reverse proxy, enable `server.forward-headers-strategy` so the rate limit sees the real client IP. Without a trusted proxy, the app uses the socket address and ignores `X-Forwarded-For`.

## Metrics

Exposed at `/actuator/prometheus`: `urls_shortened_total`, `urls_code_collisions_total`, `urls_redirects_total{result}` (`hit`, `miss`, `not_found`, `expired`), `urls_rate_limited_total{route}`, `urls_hits_flushed_total` and the HTTP server latency histogram.

## Roadmap

- Ignore bots and link previews (WhatsApp, Slack) when counting clicks
- Statistics endpoint per code, and showing the click count in the frontend
- Delete endpoint (invalidating the cache) and cleanup of expired URLs
