package com.urlshortener.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * Response payload containing click analytics and metadata for a short URL.
 */
@Schema(description = "Analytics summary and recent click breakdowns for a short URL")
public record AnalyticsResponse(
        @Schema(description = "Short code", example = "15FTGg")
        String shortCode,

        @Schema(description = "Original target URL", example = "https://spring.io/projects/spring-boot")
        String originalUrl,

        @Schema(description = "Total recorded clicks", example = "42")
        Long totalClicks,

        @Schema(description = "Creation timestamp")
        LocalDateTime createdAt,

        @Schema(description = "Expiration timestamp, or null if never expires", nullable = true)
        LocalDateTime expiresAt,

        @Schema(description = "Recent click count grouped by ISO date (YYYY-MM-DD)")
        Map<String, Long> clicksByDate,

        @Schema(description = "Recent click count grouped by detected browser/client")
        Map<String, Long> clicksByBrowser,

        @Schema(description = "Recent click count grouped by referrer")
        Map<String, Long> clicksByReferrer
) {
}
