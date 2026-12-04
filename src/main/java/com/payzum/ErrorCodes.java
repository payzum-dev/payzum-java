package com.payzum;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** The sixteen error codes the API emits. */
public final class ErrorCodes {

    public static final String API_KEY_MISSING = "API_KEY_MISSING";
    public static final String API_KEY_MALFORMED = "API_KEY_MALFORMED";
    public static final String API_KEY_NOT_FOUND = "API_KEY_NOT_FOUND";
    public static final String MERCHANT_SUSPENDED = "MERCHANT_SUSPENDED";
    public static final String RATE_LIMIT_EXCEEDED = "RATE_LIMIT_EXCEEDED";
    public static final String INVALID_REQUEST = "INVALID_REQUEST";
    public static final String CURRENCY_NOT_SUPPORTED = "CURRENCY_NOT_SUPPORTED";
    public static final String RATE_PROVIDER_DOWN = "RATE_PROVIDER_DOWN";
    public static final String QUOTA_EXCEEDED = "QUOTA_EXCEEDED";
    public static final String PAYMENT_NOT_FOUND = "PAYMENT_NOT_FOUND";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";
    public static final String AMOUNT_BELOW_MINIMUM = "AMOUNT_BELOW_MINIMUM";
    public static final String NO_ELIGIBLE_CURRENCIES = "NO_ELIGIBLE_CURRENCIES";
    public static final String RANGE_TOO_LARGE = "RANGE_TOO_LARGE";
    public static final String EXPORT_HISTORY_UNAVAILABLE = "EXPORT_HISTORY_UNAVAILABLE";
    public static final String REPORT_NOT_FOUND = "REPORT_NOT_FOUND";

    private static final Map<String, String> KNOWN = new LinkedHashMap<>();

    private static final Map<String, String> RETRYABLE = new LinkedHashMap<>();

    static {
        for (final String code : new String[] {
            API_KEY_MISSING, API_KEY_MALFORMED, API_KEY_NOT_FOUND, MERCHANT_SUSPENDED,
            RATE_LIMIT_EXCEEDED, INVALID_REQUEST, CURRENCY_NOT_SUPPORTED, RATE_PROVIDER_DOWN,
            QUOTA_EXCEEDED, PAYMENT_NOT_FOUND, INTERNAL_ERROR, AMOUNT_BELOW_MINIMUM,
            NO_ELIGIBLE_CURRENCIES, RANGE_TOO_LARGE, EXPORT_HISTORY_UNAVAILABLE, REPORT_NOT_FOUND,
        }) {
            KNOWN.put(code, code);
        }

        for (final String code : new String[] { RATE_LIMIT_EXCEEDED, INTERNAL_ERROR, RATE_PROVIDER_DOWN }) {
            RETRYABLE.put(code, code);
        }
    }

    private ErrorCodes() {
    }

    /** Every documented code. */
    public static Map<String, String> all() {
        return Collections.unmodifiableMap(KNOWN);
    }

    /**
     * Whether the API emits this code.
     *
     * @param code the raw code
     * @return true for one of the sixteen
     */
    public static boolean isKnown(final String code) {
        return code != null && KNOWN.containsKey(code);
    }

    /**
     * Whether retrying this code is sane.
     *
     * <p>Only three codes are retryable. {@link #QUOTA_EXCEEDED} is excluded even
     * though it arrives as a 429: it means too many invoices are open at once, so
     * retrying makes it worse.
     *
     * @param code the raw code
     * @return true for the three transient failures
     */
    public static boolean isRetryable(final String code) {
        return code != null && RETRYABLE.containsKey(code);
    }
}
