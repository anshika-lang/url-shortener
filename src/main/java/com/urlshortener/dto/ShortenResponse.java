package com.urlshortener.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/**
 * Response payload returned after creating a shortened URL.
 */
@Schema(description = "Response payload containing the created short URL and metadata")
public record ShortenResponse(
        @Schema(description = "Generated or custom short code", example = "15FTGg")
        String shortCode,

        @Schema(description = "Complete resolvable short URL", example = "http://localhost:8080/15FTGg")
        String shortUrl,

        @Schema(description = "Original target URL", example = "https://spring.io/projects/spring-boot")
        String originalUrl,

        @Schema(description = "Creation timestamp")
        LocalDateTime createdAt,

        @Schema(description = "Expiration timestamp, or null if never expires", nullable = true)
        LocalDateTime expiresAt
) {
}
