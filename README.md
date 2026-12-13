# URL Shortener Service REST API

A production-ready URL Shortening Service built with **Java 17+**, **Spring Boot 3**, **PostgreSQL**, and **Redis**.

## Features

- **Collision-Free Base62 Short Codes**: Encodes PostgreSQL sequence IDs with an offset (`1_000_000_000`) into 6–7 character Base62 codes (`0-9`, `a-z`, `A-Z`), with optional custom aliases.
- **Redis Cache-Aside Pattern**: Pre-warms Redis (`url:{shortCode}`) on creation with matching TTL and falls back to PostgreSQL on cache misses.
- **Asynchronous Click Analytics**: Records click metadata (`ipAddress`, `userAgent`, `referrer`, `clickedAt`) and increments `clickCount` via `@Async` so redirect latency is unaffected.
- **Redis Rate Limiting**: Atomic fixed-window rate limiter (default: `20` URL creations per `60` seconds per IP) returning `429 Too Many Requests` when exceeded.
- **OpenAPI / Swagger UI**: Interactive API documentation at `/swagger-ui.html`.

---

## Project Structure

```text
src/main/java/com/urlshortener/
├── UrlShortenerApplication.java
├── config/
│   ├── AsyncConfig.java
│   ├── OpenApiConfig.java
│   └── RedisConfig.java
├── controller/
│   ├── AnalyticsController.java
│   └── UrlController.java
├── dto/
│   ├── AnalyticsResponse.java
│   ├── ErrorResponse.java
│   ├── ShortenRequest.java
│   └── ShortenResponse.java
├── entity/
│   ├── ClickEvent.java
│   └── UrlMapping.java
├── exception/
│   ├── AliasAlreadyExistsException.java
│   ├── GlobalExceptionHandler.java
│   ├── InvalidUrlException.java
│   ├── RateLimitExceededException.java
│   ├── UrlExpiredException.java
│   └── UrlNotFoundException.java
├── repository/
│   ├── ClickEventRepository.java
│   └── UrlMappingRepository.java
└── service/
    ├── AnalyticsService.java
    ├── Base62Encoder.java
    ├── CacheService.java
    └── UrlShortenerService.java
```

---

## Getting Started

### Prerequisites

- **Java 17** or **Java 21**
- **Maven 3.9+**
- **Docker** & **Docker Compose**

### 1. Start PostgreSQL and Redis

```bash
docker-compose up -d
```

Verify both containers are healthy:

```bash
docker-compose ps
```

### 2. Run Unit Tests

```bash
mvn test
```

### 3. Run the Application

```bash
mvn spring-boot:run
```

The API will be available at `http://localhost:8080`.
Open Swagger UI at: `http://localhost:8080/swagger-ui.html`.

---

## Testing Endpoints with `curl`

### 1. Create a Short URL (`POST /api/v1/urls`)

Auto-generated Base62 short code with a 30-day TTL:

```bash
curl -i -X POST http://localhost:8080/api/v1/urls \
  -H "Content-Type: application/json" \
  -d '{
    "originalUrl": "https://spring.io/projects/spring-boot",
    "expiresInDays": 30
  }'
```

With a custom alias:

```bash
curl -i -X POST http://localhost:8080/api/v1/urls \
  -H "Content-Type: application/json" \
  -d '{
    "originalUrl": "https://docs.spring.io/spring-boot/index.html",
    "customAlias": "sb-docs",
    "expiresInDays": 7
  }'
```

### 2. Redirect to Original URL (`GET /{shortCode}`)

Use `-i` without `-L` to inspect the `302 Found` status and `Location` header:

```bash
curl -i http://localhost:8080/15FTGh \
  -H "Referer: https://github.com/" \
  -A "Mozilla/5.0 Chrome/124.0"
```

### 3. Retrieve Click Analytics (`GET /api/v1/analytics/{shortCode}`)

```bash
curl -i http://localhost:8080/api/v1/analytics/15FTGh
```

### 4. Delete a Short URL (`DELETE /api/v1/urls/{shortCode}`)

Deletes the mapping from PostgreSQL and evicts its cache entry from Redis (`204 No Content`):

```bash
curl -i -X DELETE http://localhost:8080/api/v1/urls/15FTGh
```
