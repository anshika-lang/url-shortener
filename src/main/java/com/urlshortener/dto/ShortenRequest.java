package com.urlshortener.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload to create a shortened URL.
 */
@Schema(description = "Request payload for shortening a URL")
public record ShortenRequest(
        @Schema(description = "Target HTTP/HTTPS URL to shorten", example = "https://spring.io/projects/spring-boot")
        @NotBlank(message = "Original URL is required")
        @Size(max = 2048, message = "Original URL must not exceed 2048 characters")
        String originalUrl,

        @Schema(description = "Optional custom alias (3-10 alphanumeric, hyphen, or underscore characters)", example = "spring3", nullable = true)
        @Size(min = 3, max = 10, message = "Custom alias must be between 3 and 10 characters")
        @Pattern(regexp = "^[a-zA-Z0-9_-]+$", message = "Custom alias may only contain letters, numbers, hyphens, and underscores")
        String customAlias,

        @Schema(description = "Optional time-to-live in days", example = "30", nullable = true)
        @Min(value = 1, message = "Expiration days must be at least 1")
        @Max(value = 3650, message = "Expiration days must not exceed 3650")
        Integer expiresInDays
) {
}
