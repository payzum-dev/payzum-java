package com.payzum;

/** A structured error returned by the API. */
public final class PayzumApiException extends PayzumException {

    private static final long serialVersionUID = 1L;

    private final int statusCode;

    private final String code;

    private final String serverMessage;

    private final String legacySlug;

    private final Integer retryAfterSeconds;

    /**
     * Creates the exception.
     *
     * @param statusCode        the HTTP status
     * @param code              the raw wire code, always present
     * @param message           the server message
     * @param legacySlug        the buyer surface's legacy {@code error} field, when present
     * @param retryAfterSeconds what the server asked us to wait, when it said so
     */
    public PayzumApiException(
            final int statusCode,
            final String code,
            final String message,
            final String legacySlug,
            final Integer retryAfterSeconds) {
        super("payzum: " + statusCode + " " + code + ": " + message);
        this.statusCode = statusCode;
        this.code = code;
        this.serverMessage = message;
        this.legacySlug = legacySlug;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /**
     * The HTTP status.
     *
     * @return the status
     */
    public int statusCode() {
        return statusCode;
    }

    /**
     * The raw code, even when the API adds one this SDK does not know.
     *
     * @return the code
     */
    public String code() {
        return code;
    }

    /**
     * The message the server sent. Diagnostic only.
     *
     * @return the message
     */
    public String serverMessage() {
        return serverMessage;
    }

    /**
     * The buyer surface's legacy slug, when the API sent one.
     *
     * @return the slug, or null
     */
    public String legacySlug() {
        return legacySlug;
    }

    /**
     * Seconds the server asked us to wait, when it said so.
     *
     * @return the delay, or null
     */
    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }

    /**
     * Whether this code is one of the sixteen documented values.
     *
     * @return true when known
     */
    public boolean isKnownCode() {
        return ErrorCodes.isKnown(code);
    }

    /**
     * Whether the client may retry this error.
     *
     * @return true for the three retryable codes
     */
    public boolean isRetryable() {
        return ErrorCodes.isRetryable(code);
    }
}
