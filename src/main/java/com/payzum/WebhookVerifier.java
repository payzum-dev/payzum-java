package com.payzum;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verification for the three webhook families Payzum sends.
 *
 * <p>They are NOT interchangeable, and confusing them is the most expensive
 * mistake you can make with this API — 20 of the 21 Payzum cart plugins read
 * {@code x-payzum-signature} (the mass-payout header) for a payment IPN. The
 * signature never verifies, deliveries 401, the gateway retries five times and
 * dead-letters, and the order is silently never fulfilled.
 *
 * <ul>
 *   <li>payment IPN — HMAC-SHA-512, {@code x-nowpayments-sig}, key-sorted JSON</li>
 *   <li>CoinPayments IPN — HMAC-SHA-512, {@code HMAC}, form-urlencoded</li>
 *   <li>mass payout — HMAC-SHA-256, {@code X-Payzum-Signature}, JSON as sent</li>
 * </ul>
 *
 * <p>Header names are fixed and owned by this class. They are deliberately not
 * parameters: a setting is an invitation to fill it with the wrong value, which
 * is precisely how the plugins went wrong.
 */
public final class WebhookVerifier {

    /**
     * The five event types the payment IPN emits — five, not two.
     *
     * <p>An integration that handles only paid/expired silently discards the three
     * others, including the two that matter for security. There is deliberately no
     * {@code invoice.partial} and no cancellation event: the gateway sends no IPN
     * for those.
     */
    public static final List<String> IPN_EVENT_TYPES = Collections.unmodifiableList(Arrays.asList(
            "invoice.paid",
            "invoice.expired",
            "late_deposit_received",
            "wrong_token_received",
            "suspicious_token_received"));

    /** The payment IPN signature header. Fixed — see the class documentation. */
    public static final String PAYMENT_IPN_HEADER = "x-nowpayments-sig";

    /** The mass-payout header. Note this is NOT the payment IPN header. */
    public static final String MASS_PAYOUT_HEADER = "x-payzum-signature";

    /** The CoinPayments-mode header. */
    public static final String COINPAYMENTS_HEADER = "hmac";

    /** The deduplication header. Unsigned — prefer {@link #eventIdFromPayload(Map)}. */
    public static final String EVENT_ID_HEADER = "x-payzum-event-id";

    /** The default replay window: ten minutes, in both directions. */
    public static final long DEFAULT_REPLAY_WINDOW_SECONDS = 600L;

    private static final String[] EVENT_ID_KEYS = { "event_id", "eventId", "ipn_id" };

    private final String secret;

    private final long replayWindowSeconds;

    /**
     * Creates a verifier with the documented ten-minute window.
     *
     * @param secret the webhook secret
     * @throws PayzumSignatureException when the secret is empty
     */
    public WebhookVerifier(final String secret) {
        this(secret, DEFAULT_REPLAY_WINDOW_SECONDS);
    }

    /**
     * Creates a verifier with a custom replay window.
     *
     * @param secret              the webhook secret
     * @param replayWindowSeconds how far from now a signed timestamp may be
     * @throws PayzumSignatureException when the secret is empty or the window is not positive
     */
    public WebhookVerifier(final String secret, final long replayWindowSeconds) {
        if (secret == null || secret.isEmpty()) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.MALFORMED_PAYLOAD,
                    "webhook secret is empty; it is shown once, at merchant creation or rotation");
        }

        if (replayWindowSeconds <= 0) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.MALFORMED_PAYLOAD, "replay window must be positive");
        }

        this.secret = secret;
        this.replayWindowSeconds = replayWindowSeconds;
    }

    /**
     * Verify a payment IPN and return its decoded payload.
     *
     * <p>{@code rawBody} must be the bytes exactly as received, before any
     * parsing: re-serialising reorders keys and breaks the signature.
     *
     * @param rawBody the raw request body
     * @param headers request headers; name lookup is case-insensitive
     * @param now     the clock to compare against, or null for the system clock
     * @return the decoded payload, with numbers as exact strings
     * @throws PayzumSignatureException when verification fails
     */
    public Map<String, Object> verifyPaymentIpn(
            final String rawBody, final Map<String, String> headers, final Instant now) {
        assertSignature(rawBody, headers, PAYMENT_IPN_HEADER, true);

        final Map<String, Object> payload = Json.decode(rawBody);
        assertFresh(payload.get("event_at"), now);

        // The event id is signed inside the body; the header is only an
        // optimisation. If they disagree, this is not the delivery that was
        // signed, and deduplicating on the header would let a captured body be
        // replayed with a fresh id inside the replay window.
        final String headerId = eventId(headers);
        if (headerId != null && !headerId.equals(eventIdFromPayload(payload))) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.BAD_SIGNATURE,
                    "x-payzum-event-id does not match the signed event_id");
        }

        return payload;
    }

    /**
     * Verify a mass-payout webhook and return its payload.
     *
     * @param rawBody the raw request body
     * @param headers request headers
     * @param now     the clock to compare against, or null for the system clock
     * @return the decoded payload
     * @throws PayzumSignatureException when verification fails
     */
    public Map<String, Object> verifyMassPayout(
            final String rawBody, final Map<String, String> headers, final Instant now) {
        assertSignature(rawBody, headers, MASS_PAYOUT_HEADER, false);

        final Map<String, Object> payload = Json.decode(rawBody);
        assertFresh(payload.get("eventAt"), now);

        final String headerId = eventId(headers);
        if (headerId != null && !headerId.equals(eventIdFromPayload(payload))) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.BAD_SIGNATURE,
                    "x-payzum-event-id does not match the signed eventId");
        }

        return payload;
    }

    /**
     * Verify a CoinPayments-shaped IPN and return its form fields.
     *
     * <p>There is no freshness check: the payload carries no timestamp, so a
     * replay window is impossible. Deduplicating on {@code ipn_id} is the only
     * defence available, and it is the caller's job.
     *
     * @param rawBody the raw form-urlencoded body
     * @param headers request headers
     * @return the form fields
     * @throws PayzumSignatureException when verification fails
     */
    public Map<String, String> verifyCoinPaymentsIpn(final String rawBody, final Map<String, String> headers) {
        assertSignature(rawBody, headers, COINPAYMENTS_HEADER, true);

        final Map<String, String> fields = new LinkedHashMap<>();

        for (final String pair : rawBody.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }

            final int separator = pair.indexOf('=');
            final String key = separator < 0 ? pair : pair.substring(0, separator);
            final String value = separator < 0 ? "" : pair.substring(separator + 1);

            fields.put(decodeForm(key), decodeForm(value));
        }

        return fields;
    }

    /**
     * The deduplication id from the header.
     *
     * <p>The header is NOT covered by the signature, so prefer
     * {@link #eventIdFromPayload(Map)}, which reads the signed value.
     *
     * @param headers request headers
     * @return the header value, or null
     */
    public static String eventId(final Map<String, String> headers) {
        return headerValue(headers, EVENT_ID_HEADER);
    }

    /**
     * The deduplication id carried INSIDE the signed body.
     *
     * <p>The payment IPN signs {@code event_id}, a mass payout signs
     * {@code eventId} and a CoinPayments IPN signs {@code ipn_id}. Retries reuse
     * the value, so a second delivery with the same id must be a no-op — and
     * because it is inside the signed body, an attacker cannot forge a new one
     * from a captured delivery.
     *
     * @param payload a verified payload
     * @return the signed id, or null
     */
    public static String eventIdFromPayload(final Map<String, Object> payload) {
        for (final String key : EVENT_ID_KEYS) {
            final Object value = payload.get(key);

            if (value instanceof String && !((String) value).isEmpty()) {
                return (String) value;
            }
        }

        return null;
    }

    /**
     * Whether the event is one of the five documented types.
     *
     * @param eventType the event name
     * @return true for a documented type
     */
    public static boolean isIpnEventType(final String eventType) {
        return eventType != null && IPN_EVENT_TYPES.contains(eventType);
    }

    private void assertSignature(
            final String rawBody,
            final Map<String, String> headers,
            final String headerName,
            final boolean sha512) {
        final String provided = headerValue(headers, headerName);

        if (provided == null || provided.isEmpty()) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.MISSING_HEADER,
                    "missing \"" + headerName + "\" header. If you are seeing \"x-payzum-signature\" instead, "
                            + "that is the mass-payout header and this is a different webhook family.");
        }

        final byte[] expected = hmac(rawBody, sha512);
        final String given = provided.trim().toLowerCase(Locale.ROOT);

        // Hex is case-insensitive. Check the decoded length before comparing, so a
        // truncated signature cannot reach the fixed-time comparison at all.
        if (given.length() != expected.length * 2) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.BAD_SIGNATURE, "webhook signature has the wrong length");
        }

        final byte[] decoded = new byte[expected.length];

        for (int index = 0; index < expected.length; index++) {
            final int high = hexValue(given.charAt(index * 2));
            final int low = hexValue(given.charAt(index * 2 + 1));

            if (high < 0 || low < 0) {
                throw new PayzumSignatureException(
                        PayzumSignatureException.BAD_SIGNATURE, "webhook signature is not hexadecimal");
            }

            decoded[index] = (byte) ((high << 4) | low);
        }

        if (!MessageDigest.isEqual(expected, decoded)) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.BAD_SIGNATURE,
                    "signature does not match. Verify against the RAW request bytes before parsing the JSON — "
                            + "re-serialising reorders keys and breaks it.");
        }
    }

    private byte[] hmac(final String rawBody, final boolean sha512) {
        try {
            final Mac mac = Mac.getInstance(sha512 ? "HmacSHA512" : "HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), mac.getAlgorithm()));

            return mac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8));
        } catch (final java.security.GeneralSecurityException exception) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.BAD_SIGNATURE, "HMAC is unavailable: " + exception.getMessage());
        }
    }

    private static int hexValue(final char character) {
        if (character >= '0' && character <= '9') {
            return character - '0';
        }

        final char lower = Character.toLowerCase(character);

        if (lower >= 'a' && lower <= 'f') {
            return lower - 'a' + 10;
        }

        return -1;
    }

    private void assertFresh(final Object rawTimestamp, final Instant now) {
        if (!(rawTimestamp instanceof String) || ((String) rawTimestamp).isEmpty()) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.MALFORMED_PAYLOAD,
                    "signed payload carries no usable timestamp, so replay cannot be ruled out");
        }

        final long seconds;

        try {
            seconds = Long.parseLong((String) rawTimestamp);
        } catch (final NumberFormatException exception) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.MALFORMED_PAYLOAD, "event timestamp is not a unix second");
        }

        if (seconds < 0) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.MALFORMED_PAYLOAD, "event timestamp is not a unix second");
        }

        final long current = (now == null ? Instant.now() : now).getEpochSecond();

        // Guard both directions: a far-future timestamp is clock skew or a forged
        // replay, and neither should be accepted. Compared in seconds so an
        // arbitrary long cannot overflow and pass as fresh.
        if (Math.abs(current - seconds) > replayWindowSeconds) {
            throw new PayzumSignatureException(
                    PayzumSignatureException.STALE_EVENT,
                    "event timestamp " + seconds + " is outside the " + replayWindowSeconds
                            + "s window around " + current + ". The signature is valid — this is a replay guard.");
        }
    }

    /**
     * Case-insensitive header lookup, including the CGI form.
     *
     * <p>Frameworks normalise header casing differently — servlet containers
     * preserve it, some reverse proxies lower-case it — and matching
     * case-sensitively would work in development and fail in production.
     */
    private static String headerValue(final Map<String, String> headers, final String name) {
        if (headers == null) {
            return null;
        }

        final String direct = headers.get(name);

        if (direct != null) {
            return direct;
        }

        final String want = name.toLowerCase(Locale.ROOT).replace('_', '-');

        for (final Map.Entry<String, String> header : headers.entrySet()) {
            final String normalised = header.getKey().toLowerCase(Locale.ROOT).replace('_', '-');

            if (normalised.equals(want) || normalised.equals("http-" + want)) {
                return header.getValue();
            }
        }

        return null;
    }

    private static String decodeForm(final String value) {
        try {
            // In form encoding a '+' is a space, and a literal plus arrives as %2B.
            return java.net.URLDecoder.decode(value.replace("+", " "), StandardCharsets.UTF_8);
        } catch (final IllegalArgumentException exception) {
            return value;
        }
    }
}
