package com.payzum;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * HTTP client for the Payzum API: auth, retries, backoff, typed errors.
 *
 * <p>Only three of the sixteen error codes are retryable. {@code QUOTA_EXCEEDED}
 * arrives as a 429 and is NOT one of them — it means too many invoices are open,
 * so retrying makes the situation worse. Treating every 429 as retryable is the
 * obvious mistake.
 *
 * <p>More importantly, an unsafe request is never retried automatically: invoice
 * creation accepts an {@code Idempotency-Key}, but the API documents that as
 * best-effort with roughly 60 seconds of eventual consistency, and it does not
 * enforce order_id uniqueness. A blind retry can create a second real invoice and
 * charge twice.
 */
public final class PayzumClient {

    /** Seconds to wait before the first safe retry of a create call. */
    public static final int CONSISTENCY_WINDOW_SECONDS = 60;

    private static final int MAX_BACKOFF_SECONDS = 60;

    private static final String[] PRICE_AMOUNT_FIELDS = { "price_amount" };

    private final PayzumConfig config;

    private final PayzumTransport transport;

    private final Sleeper sleeper;

    private final PaymentsResource payments;

    private final InvoicesResource invoices;

    private final CurrenciesResource currencies;

    private final RatesResource rates;

    /**
     * Creates a client for production.
     *
     * @param apiKey the merchant API key
     */
    public PayzumClient(final String apiKey) {
        this(new PayzumConfig(apiKey));
    }

    /**
     * Creates a client.
     *
     * @param config    the validated configuration
     * @param transport a custom HTTP stack, or null for the default
     * @param sleeper   replaces the wait between retries, so tests assert backoff instead of sleeping
     */
    public PayzumClient(final PayzumConfig config, final PayzumTransport transport, final Sleeper sleeper) {
        this.config = config;
        this.transport = transport == null ? new HttpTransport(config.timeout()) : transport;
        this.sleeper = sleeper == null ? duration -> Thread.sleep(duration.toMillis()) : sleeper;

        this.payments = new PaymentsResource(this);
        this.invoices = new InvoicesResource(this);
        this.currencies = new CurrenciesResource(this);
        this.rates = new RatesResource(this);
    }

    /**
     * Creates a client.
     *
     * @param config the validated configuration
     */
    public PayzumClient(final PayzumConfig config) {
        this(config, null, null);
    }

    /**
     * Creates a client for staging, which has isolated data and separate keys.
     *
     * @param apiKey a staging API key
     * @return a client pointed at staging
     */
    public static PayzumClient sandbox(final String apiKey) {
        return new PayzumClient(
                new PayzumConfig(apiKey, PayzumConfig.SANDBOX, Duration.ofSeconds(30), 3), null, null);
    }

    /**
     * A webhook verifier for the given signing secret.
     *
     * @param webhookSecret the webhook secret
     * @return the verifier
     */
    public static WebhookVerifier webhooks(final String webhookSecret) {
        return new WebhookVerifier(webhookSecret);
    }

    /**
     * The configuration this client uses.
     *
     * @return the config
     */
    public PayzumConfig config() {
        return config;
    }

    /**
     * Invoices on the merchant surface.
     *
     * @return the resource
     */
    public PaymentsResource payments() {
        return payments;
    }

    /**
     * The buyer surface.
     *
     * @return the resource
     */
    public InvoicesResource invoices() {
        return invoices;
    }

    /**
     * The platform-wide currency catalogue.
     *
     * @return the resource
     */
    public CurrenciesResource currencies() {
        return currencies;
    }

    /**
     * Estimate and minimum-amount endpoints.
     *
     * @return the resource
     */
    public RatesResource rates() {
        return rates;
    }

    /**
     * Query {@code GET /v1/status}, unauthenticated.
     *
     * @return the status document
     */
    public Map<String, Object> health() {
        final RequestOptions options = new RequestOptions();
        options.method = "GET";
        options.path = "/v1/status";
        options.authenticated = false;

        return send(options);
    }

    Map<String, Object> send(final RequestOptions options) {
        final Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        headers.put("User-Agent", "payzum-java/" + Version.VALUE);

        if (options.extraHeaders != null) {
            headers.putAll(options.extraHeaders);
        }

        if (options.authenticated) {
            headers.put("x-api-key", config.apiKey());
        }

        String body = null;

        if (options.json != null) {
            headers.put("Content-Type", "application/json");
            body = Json.encodeExact(
                    options.json,
                    options.exactFields == null ? new String[0] : options.exactFields);
        }

        String url = config.baseUrl().replaceAll("/+$", "") + options.path;

        if (options.query != null && !options.query.isEmpty()) {
            final StringBuilder query = new StringBuilder();
            for (final Map.Entry<String, String> pair : options.query.entrySet()) {
                if (query.length() > 0) {
                    query.append('&');
                }
                query.append(URLEncoder.encode(pair.getKey(), StandardCharsets.UTF_8))
                        .append('=')
                        .append(URLEncoder.encode(pair.getValue(), StandardCharsets.UTF_8));
            }
            url += "?" + query;
        }

        int attempt = 0;

        while (true) {
            PayzumResponse response;

            try {
                response = transport.send(
                        new PayzumRequest(options.method, url, headers, body, config.timeout()));
            } catch (final PayzumTransportException exception) {
                // No response came back, so the server's state is unknown.
                if (!options.retryable || attempt >= config.maxRetries()) {
                    throw exception;
                }

                backoff(++attempt, null, options.minRetryDelay);
                continue;
            }

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return response.body().isEmpty()
                        ? new LinkedHashMap<>()
                        : Json.decode(response.body());
            }

            final PayzumApiException error = toApiException(response);

            if (!options.retryable || !error.isRetryable() || attempt >= config.maxRetries()) {
                throw error;
            }

            backoff(++attempt, error.retryAfterSeconds(), options.minRetryDelay);
        }
    }

    /**
     * Create an invoice, retrying only when it is safe.
     *
     * @param payload        the encoded create body
     * @param idempotencyKey supplying one makes a retry safe
     * @return the created invoice
     */
    Map<String, Object> createPayment(final Map<String, Object> payload, final String idempotencyKey) {
        final Map<String, String> headers = new LinkedHashMap<>();

        if (idempotencyKey != null && !idempotencyKey.isEmpty()) {
            if (idempotencyKey.length() > 255) {
                throw new PayzumValidationException("idempotencyKey", "must be 1-255 characters");
            }

            headers.put("Idempotency-Key", idempotencyKey);
        }

        final RequestOptions options = new RequestOptions();
        options.method = "POST";
        options.path = "/v1/payment";
        options.json = payload;
        options.extraHeaders = headers;
        options.authenticated = true;
        options.retryable = idempotencyKey != null && !idempotencyKey.isEmpty();
        options.exactFields = PRICE_AMOUNT_FIELDS;
        options.minRetryDelay = Duration.ofSeconds(CONSISTENCY_WINDOW_SECONDS);

        final Map<String, Object> created = send(options);

        final Object url = created.get("invoice_url");

        if (!(url instanceof String) || ((String) url).isEmpty()) {
            final Object paymentId = created.get("payment_id");
            throw new PayzumMissingInvoiceUrlException(paymentId instanceof String ? (String) paymentId : null);
        }

        return created;
    }

    /**
     * Honour Retry-After when the server sends it; otherwise exponential backoff
     * with jitter, so a fleet does not resynchronise after a shared outage.
     *
     * <p>The delay never dips below the per-request floor (the consistency window,
     * for creates) and never exceeds {@link #MAX_BACKOFF_SECONDS}, so a hostile
     * Retry-After cannot park a caller for months or overflow.
     */
    private void backoff(final int attempt, final Integer retryAfterSeconds, final Duration floor) {
        final double base;

        if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            base = Math.min(retryAfterSeconds, MAX_BACKOFF_SECONDS);
        } else {
            base = Math.min(Math.pow(2, attempt), MAX_BACKOFF_SECONDS);
        }

        double seconds = Math.max(base, floor == null ? 0 : floor.getSeconds());
        seconds = Math.min(seconds, MAX_BACKOFF_SECONDS);

        final double jitter = ThreadLocalRandom.current().nextDouble();

        try {
            sleeper.sleep(Duration.ofMillis((long) ((seconds + jitter) * 1000)));
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new PayzumTransportException("payzum: backoff interrupted", exception);
        }
    }

    private static PayzumApiException toApiException(final PayzumResponse response) {
        Map<String, Object> decoded;

        try {
            decoded = Json.decode(response.body());
        } catch (final PayzumValidationException exception) {
            // A proxy error page is not an API error, but it still has to surface
            // as something typed rather than crash the caller.
            final String text = response.body().trim();
            return new PayzumApiException(
                    response.statusCode(),
                    "UNKNOWN",
                    text.isEmpty() ? "non-JSON error response" : text,
                    null,
                    response.retryAfterSeconds());
        }

        final Object rawCode = decoded.get("code");
        final String code = rawCode instanceof String && !((String) rawCode).isEmpty()
                ? (String) rawCode
                : "UNKNOWN";

        final Object message = decoded.get("message");
        final Object slug = decoded.get("error");

        return new PayzumApiException(
                response.statusCode(),
                code,
                message instanceof String ? (String) message : "unknown API error",
                slug instanceof String ? (String) slug : null,
                response.retryAfterSeconds());
    }

    /** Replaces the wait between retries. */
    @FunctionalInterface
    public interface Sleeper {

        /**
         * Wait.
         *
         * @param duration how long to wait
         * @throws InterruptedException when the caller is interrupted
         */
        void sleep(Duration duration) throws InterruptedException;
    }

    /** Describes one request internally. */
    static final class RequestOptions {

        String method = "GET";

        String path = "/";

        Map<String, String> query;

        Map<String, Object> json;

        Map<String, String> extraHeaders;

        boolean authenticated = true;

        boolean retryable = true;

        String[] exactFields;

        Duration minRetryDelay = Duration.ZERO;
    }

    /** Package-internal reads that work on every target. */
    static Object field(final Map<String, Object> document, final String key) {
        return document == null ? null : document.get(key);
    }

    static String stringField(final Map<String, Object> document, final String key) {
        final Object value = field(document, key);
        return value instanceof String ? (String) value : null;
    }

    static int intField(final Map<String, Object> document, final String key) {
        final Object value = field(document, key);

        if (value instanceof String) {
            try {
                return Integer.parseInt((String) value);
            } catch (final NumberFormatException exception) {
                return 0;
            }
        }

        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}
