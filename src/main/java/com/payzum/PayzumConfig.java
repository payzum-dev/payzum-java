package com.payzum;

import java.time.Duration;

/** Client configuration, validated once at construction. */
public final class PayzumConfig {

    /** The production API host. Note that {@code api.payzum.com} does NOT serve the API. */
    public static final String PRODUCTION = "https://merchant.payzum.com";

    /** Staging: isolated data and separate API keys. */
    public static final String SANDBOX = "https://staging.payzum.com";

    private final String apiKey;

    private final String baseUrl;

    private final Duration timeout;

    private final int maxRetries;

    /**
     * Creates a production configuration.
     *
     * @param apiKey the merchant API key
     */
    public PayzumConfig(final String apiKey) {
        this(apiKey, PRODUCTION, Duration.ofSeconds(30), 3);
    }

    /**
     * Creates a configuration.
     *
     * @param apiKey     the merchant API key
     * @param baseUrl    the API host; must be https
     * @param timeout    per-request timeout, at least one second
     * @param maxRetries attempts after the first, for retryable failures only
     * @throws PayzumValidationException when a value cannot work
     */
    public PayzumConfig(final String apiKey, final String baseUrl, final Duration timeout, final int maxRetries) {
        // The server checks length >= 32 and nothing else — no hex, no fixed 64.
        // Being stricter here would reject keys the API accepts.
        if (apiKey == null || apiKey.length() < 32) {
            throw new PayzumValidationException(
                    "apiKey", "must be at least 32 characters; keys come from Dashboard → Settings → API Keys");
        }

        if (baseUrl == null || !baseUrl.startsWith("https://")) {
            throw new PayzumValidationException("baseUrl", "must be https — the API key travels in a header");
        }

        if (timeout == null || timeout.compareTo(Duration.ofSeconds(1)) < 0) {
            throw new PayzumValidationException("timeout", "must be at least 1 second");
        }

        if (maxRetries < 0) {
            throw new PayzumValidationException("maxRetries", "cannot be negative");
        }

        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.timeout = timeout;
        this.maxRetries = maxRetries;
    }

    /**
     * The merchant API key.
     *
     * @return the key
     */
    public String apiKey() {
        return apiKey;
    }

    /**
     * The API host.
     *
     * @return the base URL
     */
    public String baseUrl() {
        return baseUrl;
    }

    /**
     * Per-request timeout.
     *
     * @return the timeout
     */
    public Duration timeout() {
        return timeout;
    }

    /**
     * Attempts after the first, for retryable failures only.
     *
     * @return the retry budget
     */
    public int maxRetries() {
        return maxRetries;
    }
}
