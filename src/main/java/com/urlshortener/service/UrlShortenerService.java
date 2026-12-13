package com.urlshortener.service;

import com.urlshortener.dto.ShortenRequest;
import com.urlshortener.dto.ShortenResponse;
import com.urlshortener.entity.UrlMapping;
import com.urlshortener.exception.AliasAlreadyExistsException;
import com.urlshortener.exception.InvalidUrlException;
import com.urlshortener.exception.RateLimitExceededException;
import com.urlshortener.exception.UrlExpiredException;
import com.urlshortener.exception.UrlNotFoundException;
import com.urlshortener.repository.ClickEventRepository;
import com.urlshortener.repository.UrlMappingRepository;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Core service handling URL validation, short code generation, cache-aside resolution,
 * rate-limit enforcement, and deletion.
 */
@Slf4j
@Service
public class UrlShortenerService {

    private static final Set<String> RESERVED_ALIASES = Set.of(
            "api", "swagger-ui", "v3", "actuator", "health", "error"
    );

    private final UrlMappingRepository urlMappingRepository;
    private final ClickEventRepository clickEventRepository;
    private final Base62Encoder base62Encoder;
    private final CacheService cacheService;
    private final String baseUrl;
    private final int rateLimitMaxRequests;
    private final long rateLimitWindowSeconds;

    public UrlShortenerService(
            UrlMappingRepository urlMappingRepository,
            ClickEventRepository clickEventRepository,
            Base62Encoder base62Encoder,
            CacheService cacheService,
            @Value("${app.base-url:http://localhost:8080}") String baseUrl,
            @Value("${app.rate-limit.max-requests:20}") int rateLimitMaxRequests,
            @Value("${app.rate-limit.window-seconds:60}") long rateLimitWindowSeconds) {
        this.urlMappingRepository = urlMappingRepository;
        this.clickEventRepository = clickEventRepository;
        this.base62Encoder = base62Encoder;
        this.cacheService = cacheService;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.rateLimitMaxRequests = rateLimitMaxRequests;
        this.rateLimitWindowSeconds = rateLimitWindowSeconds;
    }

    /**
     * Validates, persists, and caches a new shortened URL mapping.
     */
    @Transactional
    public ShortenResponse shortenUrl(ShortenRequest request, String clientIp) {
        if (cacheService.isRateLimited(clientIp, rateLimitMaxRequests, rateLimitWindowSeconds)) {
            throw new RateLimitExceededException(
                    "Rate limit exceeded. Maximum " + rateLimitMaxRequests
                            + " URL creations allowed per " + rateLimitWindowSeconds + " seconds."
            );
        }

        String normalizedUrl = validateAndNormalizeUrl(request.originalUrl());
        LocalDateTime expiresAt = request.expiresInDays() != null
                ? LocalDateTime.now().plusDays(request.expiresInDays())
                : null;

        UrlMapping savedMapping;
        if (request.customAlias() != null && !request.customAlias().isBlank()) {
            String alias = request.customAlias().trim();
            validateCustomAliasAvailability(alias);

            UrlMapping mapping = UrlMapping.builder()
                    .shortCode(alias)
                    .originalUrl(normalizedUrl)
                    .expiresAt(expiresAt)
                    .clickCount(0L)
                    .build();
            savedMapping = urlMappingRepository.save(mapping);
        } else {
            UrlMapping mapping = UrlMapping.builder()
                    .originalUrl(normalizedUrl)
                    .expiresAt(expiresAt)
                    .clickCount(0L)
                    .build();
            UrlMapping persisted = urlMappingRepository.save(mapping);
            String generatedCode = generateCollisionFreeCode(persisted.getId());
            persisted.setShortCode(generatedCode);
            savedMapping = urlMappingRepository.save(persisted);
        }

        cacheService.cacheUrl(savedMapping.getShortCode(), savedMapping.getOriginalUrl(), savedMapping.getExpiresAt());
        log.info("Created short URL shortCode={} expiresAt={}", savedMapping.getShortCode(), savedMapping.getExpiresAt());

        return new ShortenResponse(
                savedMapping.getShortCode(),
                baseUrl + "/" + savedMapping.getShortCode(),
                savedMapping.getOriginalUrl(),
                savedMapping.getCreatedAt(),
                savedMapping.getExpiresAt()
        );
    }

    /**
     * Resolves a short code to its original URL using the Redis cache-aside pattern.
     */
    @Transactional(readOnly = true)
    public String resolveOriginalUrl(String shortCode) {
        Optional<String> cachedUrl = cacheService.getCachedUrl(shortCode);
        if (cachedUrl.isPresent()) {
            return cachedUrl.get();
        }

        UrlMapping mapping = urlMappingRepository.findByShortCode(shortCode)
                .orElseThrow(() -> new UrlNotFoundException("Short URL not found for code: " + shortCode));

        if (mapping.isExpired()) {
            throw new UrlExpiredException("Short URL has expired for code: " + shortCode);
        }

        cacheService.cacheUrl(shortCode, mapping.getOriginalUrl(), mapping.getExpiresAt());
        return mapping.getOriginalUrl();
    }

    /**
     * Deletes a short URL mapping and its click history from PostgreSQL and evicts it from Redis.
     */
    @Transactional
    public void deleteUrl(String shortCode) {
        UrlMapping mapping = urlMappingRepository.findByShortCode(shortCode)
                .orElseThrow(() -> new UrlNotFoundException("Short URL not found for code: " + shortCode));

        clickEventRepository.deleteByShortCode(shortCode);
        urlMappingRepository.delete(mapping);
        cacheService.evictUrl(shortCode);
        log.info("Deleted short URL shortCode={}", shortCode);
    }

    private String validateAndNormalizeUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new InvalidUrlException("Original URL must not be blank");
        }
        String trimmed = rawUrl.trim();
        try {
            URI uri = new URI(trimmed);
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                throw new InvalidUrlException("URL must use http or https protocol");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new InvalidUrlException("URL must contain a valid host");
            }
            return trimmed;
        } catch (URISyntaxException ex) {
            throw new InvalidUrlException("Malformed URL: " + trimmed);
        }
    }

    private void validateCustomAliasAvailability(String alias) {
        if (RESERVED_ALIASES.contains(alias.toLowerCase())) {
            throw new AliasAlreadyExistsException("Custom alias '" + alias + "' is reserved");
        }
        if (urlMappingRepository.existsByShortCode(alias)) {
            throw new AliasAlreadyExistsException("Custom alias '" + alias + "' is already in use");
        }
    }

    private String generateCollisionFreeCode(Long id) {
        long candidate = id;
        String code = base62Encoder.encode(candidate);
        while (urlMappingRepository.existsByShortCode(code)) {
            candidate += 1_000_000L;
            code = base62Encoder.encode(candidate);
        }
        return code;
    }
}
