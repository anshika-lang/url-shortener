package com.urlshortener.service;

import org.springframework.stereotype.Service;

/**
 * Collision-free Base62 encoder/decoder for converting numeric database IDs
 * into compact URL-safe short codes.
 */
@Service
public class Base62Encoder {

    private static final String ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int BASE = ALPHABET.length();

    /**
     * Offset applied to sequential IDs so generated codes start at 6 characters ("15FTGg" for ID 0).
     */
    private static final long ID_OFFSET = 1_000_000_000L;

    /**
     * Encodes a non-negative database ID into a Base62 string.
     *
     * @param id non-negative numeric identifier
     * @return Base62-encoded short code (6+ characters)
     */
    public String encode(long id) {
        if (id < 0) {
            throw new IllegalArgumentException("ID must be non-negative");
        }
        if (id > Long.MAX_VALUE - ID_OFFSET) {
            throw new IllegalArgumentException("ID exceeds encodable range");
        }

        long value = id + ID_OFFSET;
        StringBuilder sb = new StringBuilder();
        while (value > 0) {
            int remainder = (int) (value % BASE);
            sb.append(ALPHABET.charAt(remainder));
            value /= BASE;
        }
        return sb.reverse().toString();
    }

    /**
     * Decodes a Base62 short code back to its original non-negative database ID.
     *
     * @param shortCode Base62-encoded string
     * @return decoded database ID
     */
    public long decode(String shortCode) {
        if (shortCode == null || shortCode.isBlank()) {
            throw new IllegalArgumentException("Short code must not be null or blank");
        }

        long value = 0L;
        for (int i = 0; i < shortCode.length(); i++) {
            char c = shortCode.charAt(i);
            int index = ALPHABET.indexOf(c);
            if (index < 0) {
                throw new IllegalArgumentException("Invalid Base62 character: " + c);
            }
            value = value * BASE + index;
        }

        long decodedId = value - ID_OFFSET;
        if (decodedId < 0) {
            throw new IllegalArgumentException("Short code does not represent a valid encoded ID");
        }
        return decodedId;
    }
}
