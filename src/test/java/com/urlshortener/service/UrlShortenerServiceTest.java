package com.urlshortener.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UrlShortenerServiceTest {

    @Mock
    private UrlMappingRepository urlMappingRepository;

    @Mock
    private ClickEventRepository clickEventRepository;

    @Mock
    private CacheService cacheService;

    private Base62Encoder base62Encoder;
    private UrlShortenerService urlShortenerService;

    @BeforeEach
    void setUp() {
        base62Encoder = new Base62Encoder();
        urlShortenerService = new UrlShortenerService(
                urlMappingRepository,
                clickEventRepository,
                base62Encoder,
                cacheService,
                "http://localhost:8080/",
                20,
                60
        );
    }

    @Test
    void shortenUrl_shouldGenerateBase62CodeAndWarmRedisCache() {
        ShortenRequest request = new ShortenRequest("https://spring.io/projects/spring-boot", null, 30);
        when(cacheService.isRateLimited("127.0.0.1", 20, 60)).thenReturn(false);
        when(urlMappingRepository.save(any(UrlMapping.class))).thenAnswer(invocation -> {
            UrlMapping mapping = invocation.getArgument(0);
            if (mapping.getId() == null) {
                mapping.setId(1L);
                mapping.setCreatedAt(LocalDateTime.now());
            }
            return mapping;
        });
        String expectedCode = base62Encoder.encode(1L);
        when(urlMappingRepository.existsByShortCode(expectedCode)).thenReturn(false);

        ShortenResponse response = urlShortenerService.shortenUrl(request, "127.0.0.1");

        assertThat(response.shortCode()).isEqualTo(expectedCode);
        assertThat(response.shortUrl()).isEqualTo("http://localhost:8080/" + expectedCode);
        assertThat(response.originalUrl()).isEqualTo("https://spring.io/projects/spring-boot");
        assertThat(response.expiresAt()).isNotNull();

        verify(urlMappingRepository, times(2)).save(any(UrlMapping.class));
        verify(cacheService).cacheUrl(eq(expectedCode), eq("https://spring.io/projects/spring-boot"), any(LocalDateTime.class));
    }

    @Test
    void shortenUrl_withCustomAlias_shouldPersistAliasAndCache() {
        ShortenRequest request = new ShortenRequest("https://example.com/docs", "my-docs", null);
        when(cacheService.isRateLimited("10.0.0.1", 20, 60)).thenReturn(false);
        when(urlMappingRepository.existsByShortCode("my-docs")).thenReturn(false);
        when(urlMappingRepository.save(any(UrlMapping.class))).thenAnswer(invocation -> {
            UrlMapping mapping = invocation.getArgument(0);
            mapping.setId(10L);
            mapping.setCreatedAt(LocalDateTime.now());
            return mapping;
        });

        ShortenResponse response = urlShortenerService.shortenUrl(request, "10.0.0.1");

        assertThat(response.shortCode()).isEqualTo("my-docs");
        assertThat(response.shortUrl()).isEqualTo("http://localhost:8080/my-docs");
        assertThat(response.expiresAt()).isNull();
        verify(cacheService).cacheUrl("my-docs", "https://example.com/docs", null);
    }

    @Test
    void shortenUrl_withDuplicateCustomAlias_shouldThrowConflictException() {
        ShortenRequest request = new ShortenRequest("https://example.com", "taken1", null);
        when(cacheService.isRateLimited("127.0.0.1", 20, 60)).thenReturn(false);
        when(urlMappingRepository.existsByShortCode("taken1")).thenReturn(true);

        assertThatThrownBy(() -> urlShortenerService.shortenUrl(request, "127.0.0.1"))
                .isInstanceOf(AliasAlreadyExistsException.class)
                .hasMessageContaining("taken1");

        verify(urlMappingRepository, never()).save(any());
    }

    @Test
    void shortenUrl_withInvalidScheme_shouldThrowInvalidUrlException() {
        ShortenRequest request = new ShortenRequest("ftp://example.com/file", null, null);
        when(cacheService.isRateLimited("127.0.0.1", 20, 60)).thenReturn(false);

        assertThatThrownBy(() -> urlShortenerService.shortenUrl(request, "127.0.0.1"))
                .isInstanceOf(InvalidUrlException.class)
                .hasMessageContaining("http or https");

        verifyNoInteractions(urlMappingRepository);
    }

    @Test
    void shortenUrl_whenRateLimited_shouldThrowRateLimitExceededException() {
        ShortenRequest request = new ShortenRequest("https://example.com", null, null);
        when(cacheService.isRateLimited("192.168.1.10", 20, 60)).thenReturn(true);

        assertThatThrownBy(() -> urlShortenerService.shortenUrl(request, "192.168.1.10"))
                .isInstanceOf(RateLimitExceededException.class);

        verifyNoInteractions(urlMappingRepository);
    }

    @Test
    void resolveOriginalUrl_onCacheHit_shouldReturnWithoutQueryingDatabase() {
        when(cacheService.getCachedUrl("15FTGh")).thenReturn(Optional.of("https://spring.io"));

        String resolved = urlShortenerService.resolveOriginalUrl("15FTGh");

        assertThat(resolved).isEqualTo("https://spring.io");
        verifyNoInteractions(urlMappingRepository);
    }

    @Test
    void resolveOriginalUrl_onCacheMiss_shouldQueryDatabaseAndPopulateCache() {
        LocalDateTime expiresAt = LocalDateTime.now().plusDays(7);
        UrlMapping mapping = UrlMapping.builder()
                .id(1L)
                .shortCode("15FTGh")
                .originalUrl("https://spring.io")
                .expiresAt(expiresAt)
                .build();

        when(cacheService.getCachedUrl("15FTGh")).thenReturn(Optional.empty());
        when(urlMappingRepository.findByShortCode("15FTGh")).thenReturn(Optional.of(mapping));

        String resolved = urlShortenerService.resolveOriginalUrl("15FTGh");

        assertThat(resolved).isEqualTo("https://spring.io");
        verify(cacheService).cacheUrl("15FTGh", "https://spring.io", expiresAt);
    }

    @Test
    void resolveOriginalUrl_whenMissing_shouldThrowUrlNotFoundException() {
        when(cacheService.getCachedUrl("missing")).thenReturn(Optional.empty());
        when(urlMappingRepository.findByShortCode("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> urlShortenerService.resolveOriginalUrl("missing"))
                .isInstanceOf(UrlNotFoundException.class);
    }

    @Test
    void resolveOriginalUrl_whenExpired_shouldThrowUrlExpiredException() {
        UrlMapping expiredMapping = UrlMapping.builder()
                .id(2L)
                .shortCode("old123")
                .originalUrl("https://example.com")
                .expiresAt(LocalDateTime.now().minusMinutes(5))
                .build();

        when(cacheService.getCachedUrl("old123")).thenReturn(Optional.empty());
        when(urlMappingRepository.findByShortCode("old123")).thenReturn(Optional.of(expiredMapping));

        assertThatThrownBy(() -> urlShortenerService.resolveOriginalUrl("old123"))
                .isInstanceOf(UrlExpiredException.class);

        verify(cacheService, never()).cacheUrl(any(), any(), any());
    }

    @Test
    void deleteUrl_shouldDeleteFromPostgresAndEvictRedis() {
        UrlMapping mapping = UrlMapping.builder()
                .id(3L)
                .shortCode("del123")
                .originalUrl("https://example.com")
                .build();
        when(urlMappingRepository.findByShortCode("del123")).thenReturn(Optional.of(mapping));

        urlShortenerService.deleteUrl("del123");

        verify(clickEventRepository).deleteByShortCode("del123");
        verify(urlMappingRepository).delete(mapping);
        verify(cacheService).evictUrl("del123");
    }

    @Test
    void deleteUrl_whenMissing_shouldThrowUrlNotFoundException() {
        when(urlMappingRepository.findByShortCode("unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> urlShortenerService.deleteUrl("unknown"))
                .isInstanceOf(UrlNotFoundException.class);

        verify(cacheService, never()).evictUrl(any());
    }
}
