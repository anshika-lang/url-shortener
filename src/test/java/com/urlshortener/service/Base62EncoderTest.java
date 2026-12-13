package com.urlshortener.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class Base62EncoderTest {

    private Base62Encoder encoder;

    @BeforeEach
    void setUp() {
        encoder = new Base62Encoder();
    }

    @Test
    void encode_shouldProduceSixToTenCharBase62StringForPositiveIds() {
        String codeForZero = encoder.encode(0L);
        String codeForOne = encoder.encode(1L);
        String codeForMillion = encoder.encode(1_000_000L);

        assertThat(codeForZero).hasSizeGreaterThanOrEqualTo(6).matches("^[0-9a-zA-Z]+$");
        assertThat(codeForOne).hasSizeGreaterThanOrEqualTo(6).matches("^[0-9a-zA-Z]+$");
        assertThat(codeForMillion).hasSizeBetween(6, 10).matches("^[0-9a-zA-Z]+$");
        assertThat(codeForZero).isNotEqualTo(codeForOne);
    }

    @Test
    void encode_shouldBeCollisionFreeAcrossSequentialIds() {
        Set<String> generated = new HashSet<>();
        for (long id = 1; id <= 1_000; id++) {
            generated.add(encoder.encode(id));
        }
        assertThat(generated).hasSize(1_000);
    }

    @Test
    void decode_shouldRoundTripEncodedId() {
        long[] sampleIds = {0L, 1L, 42L, 999_999L, 123_456_789L};
        for (long id : sampleIds) {
            String encoded = encoder.encode(id);
            long decoded = encoder.decode(encoded);
            assertThat(decoded).isEqualTo(id);
        }
    }

    @Test
    void encode_shouldRejectNegativeIds() {
        assertThatThrownBy(() -> encoder.encode(-1L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("non-negative");
    }

    @Test
    void decode_shouldRejectInvalidInputs() {
        assertThatThrownBy(() -> encoder.decode(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> encoder.decode("   "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> encoder.decode("abc$12"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid Base62 character");
    }
}
