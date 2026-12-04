package com.payzum;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** A raw HTTP response. The body stays text so signatures and decimals survive. */
public final class PayzumResponse {

    private final int statusCode;

    private final String body;

    private final Map<String, String> headers;

    /**
     * Creates a response.
     *
     * @param statusCode HTTP status
     * @param body       the body, exactly as received
     * @param headers    response headers, names compared case-insensitively
     */
    public PayzumResponse(final int statusCode, final String body, final Map<String, String> headers) {
        this.statusCode = statusCode;
        this.body = body == null ? "" : body;

        final Map<String, String> normalised = new LinkedHashMap<>();
        if (headers != null) {
            for (final Map.Entry<String, String> header : headers.entrySet()) {
                normalised.put(header.getKey().toLowerCase(Locale.ROOT), header.getValue());
            }
        }

        this.headers = Collections.unmodifiableMap(normalised);
    }

    /**
     * HTTP status.
     *
     * @return the status
     */
    public int statusCode() {
        return statusCode;
    }

    /**
     * The body, exactly as received.
     *
     * @return the body
     */
    public String body() {
        return body;
    }

    /**
     * Response headers, names lower-cased.
     *
     * @return the headers
     */
    public Map<String, String> headers() {
        return headers;
    }

    /**
     * Seconds the server asked us to wait, when it said so.
     *
     * @return the delay, or null
     */
    public Integer retryAfterSeconds() {
        final String value = headers.get("retry-after");

        if (value == null) {
            return null;
        }

        try {
            final int seconds = Integer.parseInt(value.trim());
            return seconds >= 0 ? seconds : null;
        } catch (final NumberFormatException exception) {
            return null;
        }
    }

    /**
     * Set only when the API replayed an earlier idempotent request.
     *
     * @return true when the header says so
     */
    public boolean isIdempotentReplay() {
        return "true".equalsIgnoreCase(headers.get("x-payzum-idempotent-replay"));
    }
}
