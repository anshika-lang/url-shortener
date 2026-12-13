package com.urlshortener.service;

import com.urlshortener.dto.AnalyticsResponse;
import com.urlshortener.entity.ClickEvent;
import com.urlshortener.entity.UrlMapping;
import com.urlshortener.exception.UrlNotFoundException;
import com.urlshortener.repository.ClickEventRepository;
import com.urlshortener.repository.UrlMappingRepository;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records redirect click events asynchronously and aggregates analytics reports.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private static final int MAX_IP_LENGTH = 45;
    private static final int MAX_USER_AGENT_LENGTH = 512;
    private static final int MAX_REFERRER_LENGTH = 1024;

    private final ClickEventRepository clickEventRepository;
    private final UrlMappingRepository urlMappingRepository;

    /**
     * Asynchronously persists a click event and increments the aggregate click counter.
     */
    @Async("analyticsTaskExecutor")
    @Transactional
    public void recordClick(String shortCode, String ipAddress, String userAgent, String referrer) {
        try {
            ClickEvent event = ClickEvent.builder()
                    .shortCode(shortCode)
                    .clickedAt(LocalDateTime.now())
                    .ipAddress(truncate(ipAddress, MAX_IP_LENGTH))
                    .userAgent(truncate(userAgent, MAX_USER_AGENT_LENGTH))
                    .referrer(truncate(referrer, MAX_REFERRER_LENGTH))
                    .build();

            clickEventRepository.save(event);
            urlMappingRepository.incrementClickCount(shortCode);
        } catch (Exception ex) {
            log.error("Failed to record async click event for shortCode={}", shortCode, ex);
        }
    }

    /**
     * Builds an analytics summary including total clicks and recent breakdowns by date, browser, and referrer.
     */
    @Transactional(readOnly = true)
    public AnalyticsResponse getAnalytics(String shortCode) {
        UrlMapping mapping = urlMappingRepository.findByShortCode(shortCode)
                .orElseThrow(() -> new UrlNotFoundException("Short URL not found for code: " + shortCode));

        List<ClickEvent> recentEvents = clickEventRepository.findTop500ByShortCodeOrderByClickedAtDesc(shortCode);

        Map<String, Long> clicksByDate = new TreeMap<>();
        Map<String, Long> clicksByBrowser = new LinkedHashMap<>();
        Map<String, Long> clicksByReferrer = new LinkedHashMap<>();

        for (ClickEvent event : recentEvents) {
            String dateKey = event.getClickedAt().toLocalDate().toString();
            clicksByDate.merge(dateKey, 1L, Long::sum);

            String browserKey = detectBrowser(event.getUserAgent());
            clicksByBrowser.merge(browserKey, 1L, Long::sum);

            String referrerKey = extractReferrerHost(event.getReferrer());
            clicksByReferrer.merge(referrerKey, 1L, Long::sum);
        }

        return new AnalyticsResponse(
                mapping.getShortCode(),
                mapping.getOriginalUrl(),
                mapping.getClickCount(),
                mapping.getCreatedAt(),
                mapping.getExpiresAt(),
                clicksByDate,
                clicksByBrowser,
                clicksByReferrer
        );
    }

    private String detectBrowser(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return "Unknown";
        }
        String ua = userAgent.toLowerCase();
        if (ua.contains("edg/")) {
            return "Edge";
        } else if (ua.contains("opr/") || ua.contains("opera")) {
            return "Opera";
        } else if (ua.contains("chrome/") && !ua.contains("edg/")) {
            return "Chrome";
        } else if (ua.contains("firefox/")) {
            return "Firefox";
        } else if (ua.contains("safari/") && !ua.contains("chrome/")) {
            return "Safari";
        } else if (ua.contains("curl")) {
            return "curl";
        } else if (ua.contains("postman")) {
            return "Postman";
        } else if (ua.contains("bot") || ua.contains("crawler") || ua.contains("spider")) {
            return "Bot";
        }
        return "Other";
    }

    private String extractReferrerHost(String referrer) {
        if (referrer == null || referrer.isBlank()) {
            return "Direct";
        }
        try {
            URI uri = URI.create(referrer.trim());
            return uri.getHost() != null ? uri.getHost() : referrer.trim();
        } catch (IllegalArgumentException ex) {
            return referrer.trim();
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
