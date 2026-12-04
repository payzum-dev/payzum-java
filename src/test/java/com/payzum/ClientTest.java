package com.payzum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ClientTest {

    private static final String KEY = "k".repeat(64);

    private final List<Duration> sleeps = new ArrayList<>();

    private PayzumClient client(final FakeTransport transport) {
        return new PayzumClient(
                new PayzumConfig(KEY, PayzumConfig.PRODUCTION, Duration.ofSeconds(2), 3),
                transport,
                sleeps::add);
    }

    @Test
    void retriesARetryableCodeAndThenSucceeds() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.error(500, ErrorCodes.INTERNAL_ERROR))
                .respond(FakeTransport.json(200, "{\"status\":\"ok\"}"));

        client(transport).health();

        assertEquals(2, transport.calls.size());
    }

    @Test
    void doesNotRetryQuotaExceededEvenThoughItIsA429() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.error(429, ErrorCodes.QUOTA_EXCEEDED));

        final PayzumApiException error = assertThrows(
                PayzumApiException.class, () -> client(transport).payments().list());

        assertFalse(error.isRetryable());
        assertEquals(1, transport.calls.size());
    }

    @Test
    void retriesRateProviderDown() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.error(503, ErrorCodes.RATE_PROVIDER_DOWN))
                .respond(FakeTransport.json(200, "{\"estimated_amount\":\"1\"}"));

        client(transport).rates().estimate("10.00", "usd", "usdcmatic");

        assertEquals(2, transport.calls.size());
    }

    @Test
    void honoursRetryAfterOverBackoff() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.error(429, ErrorCodes.RATE_LIMIT_EXCEEDED,
                        FakeTransport.headers("Retry-After", "60")))
                .respond(FakeTransport.json(200, "{\"status\":\"ok\"}"));

        client(transport).health();

        assertTrue(sleeps.get(0).compareTo(Duration.ofSeconds(60)) >= 0, "slept " + sleeps.get(0));
    }

    @Test
    void clampsAnAbsurdRetryAfter() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.error(429, ErrorCodes.RATE_LIMIT_EXCEEDED,
                        FakeTransport.headers("Retry-After", "999999999999")))
                .respond(FakeTransport.json(200, "{\"status\":\"ok\"}"));

        client(transport).health();

        assertTrue(sleeps.get(0).compareTo(Duration.ofSeconds(61)) <= 0, "slept " + sleeps.get(0));
        assertTrue(sleeps.get(0).compareTo(Duration.ZERO) > 0, "slept " + sleeps.get(0));
    }

    @Test
    void neverRetriesACreateWithoutAnIdempotencyKey() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.error(500, ErrorCodes.INTERNAL_ERROR));

        assertThrows(PayzumApiException.class, () -> client(transport).payments().create(
                new PaymentsResource.CreatePaymentParams()
                        .priceAmount("1.00")
                        .priceCurrency("usd")
                        .payCurrency("all")));

        assertEquals(1, transport.calls.size());
        assertTrue(sleeps.isEmpty());
    }

    @Test
    void retriesACreateWithAKeyAfterTheConsistencyWindow() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.error(500, ErrorCodes.INTERNAL_ERROR))
                .respond(FakeTransport.created("pzi_x"));

        client(transport).payments().create(new PaymentsResource.CreatePaymentParams()
                .priceAmount("1.00")
                .priceCurrency("usd")
                .payCurrency("all")
                .idempotencyKey("order-1"));

        assertEquals(2, transport.calls.size());
        assertEquals("order-1", transport.calls.get(0).headers().get("Idempotency-Key"));
        assertTrue(sleeps.get(0).compareTo(Duration.ofSeconds(60)) >= 0, "slept " + sleeps.get(0));
        assertEquals(transport.calls.get(0).body(), transport.calls.get(1).body());
    }

    @Test
    void doesNotRetryATransportFailureOnCreate() {
        final FakeTransport transport = new FakeTransport()
                .fail(new PayzumTransportException("timeout", null));

        assertThrows(PayzumTransportException.class, () -> client(transport).payments().create(
                new PaymentsResource.CreatePaymentParams()
                        .priceAmount("1.00")
                        .priceCurrency("usd")
                        .payCurrency("all")));

        assertEquals(1, transport.calls.size());
    }

    @Test
    void surfacesANonJsonErrorAsATypedError() {
        final FakeTransport transport = new FakeTransport()
                .respond(new PayzumResponse(502, "<html>bad gateway</html>", null));

        final PayzumApiException error = assertThrows(
                PayzumApiException.class, () -> client(transport).payments().get("x"));

        assertEquals(502, error.statusCode());
        assertEquals("UNKNOWN", error.code());
    }

    @Test
    void surfacesAnUnknownCodeInsteadOfSwallowingIt() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.error(400, "SOMETHING_NEW"));

        final PayzumApiException error = assertThrows(
                PayzumApiException.class, () -> client(transport).payments().get("x"));

        assertEquals("SOMETHING_NEW", error.code());
        assertFalse(error.isKnownCode());
    }

    @Test
    void readsTheBuyerLegacySlugFromTheWire() {
        final FakeTransport transport = new FakeTransport().respond(new PayzumResponse(
                404,
                "{\"statusCode\":404,\"code\":\"PAYMENT_NOT_FOUND\",\"error\":\"invalid_invoice_id\",\"message\":\"nope\"}",
                null));

        final PayzumApiException error = assertThrows(
                PayzumApiException.class, () -> client(transport).payments().get("x"));

        assertEquals("invalid_invoice_id", error.legacySlug());
    }

    @Test
    void publicEndpointsSendNoApiKeyAndGetsSendNoContentType() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.json(200, "{\"status\":\"ok\"}"));

        client(transport).health();

        final PayzumRequest request = transport.calls.get(0);

        assertFalse(request.headers().containsKey("x-api-key"));
        assertFalse(request.headers().containsKey("Content-Type"));
        assertTrue(request.url().endsWith("/v1/status"));
    }

    @Test
    void identifiesItselfInTheUserAgent() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.json(200, "{\"status\":\"ok\"}"));

        client(transport).health();

        assertTrue(transport.calls.get(0).headers().get("User-Agent").startsWith("payzum-java/"));
    }

    @Test
    void rejectsAShortKeyPlainHttpASubSecondTimeoutAndANegativeBudget() {
        assertThrows(PayzumValidationException.class, () -> new PayzumConfig("too-short"));
        new PayzumConfig("k".repeat(32));

        assertThrows(PayzumValidationException.class, () ->
                new PayzumConfig(KEY, "http://merchant.payzum.com", Duration.ofSeconds(30), 3));

        assertThrows(PayzumValidationException.class, () ->
                new PayzumConfig(KEY, PayzumConfig.PRODUCTION, Duration.ofMillis(500), 3));

        assertThrows(PayzumValidationException.class, () ->
                new PayzumConfig(KEY, PayzumConfig.PRODUCTION, Duration.ofSeconds(30), -1));
    }

    @Test
    void sandboxPointsAtStaging() {
        final PayzumClient client = PayzumClient.sandbox(KEY);

        assertEquals(PayzumConfig.SANDBOX, client.config().baseUrl());
        assertEquals(60, PayzumClient.CONSISTENCY_WINDOW_SECONDS);
    }

    @Test
    void reportsACreateWithoutACheckoutUrl() {
        final FakeTransport transport = new FakeTransport().respond(FakeTransport.json(
                201, "{\"payment_id\":\"pzi_x\",\"payment_status\":\"waiting\",\"invoice_url\":null}"));

        final PayzumMissingInvoiceUrlException error = assertThrows(
                PayzumMissingInvoiceUrlException.class,
                () -> client(transport).payments().create(new PaymentsResource.CreatePaymentParams()
                        .priceAmount("1")
                        .priceCurrency("usd")
                        .payCurrency("all")));

        assertEquals("pzi_x", error.paymentId());
    }

    @Test
    void listValidatesItsArgumentsLocally() {
        final PayzumClient client = client(new FakeTransport());

        assertThrows(PayzumValidationException.class, () -> client.payments().list(0, 0, "created_at", "desc"));
        assertThrows(PayzumValidationException.class, () -> client.payments().list(101, 0, "created_at", "desc"));
        assertThrows(PayzumValidationException.class, () -> client.payments().list(10, -1, "created_at", "desc"));
        assertThrows(PayzumValidationException.class, () -> client.payments().list(10, 0, "nonsense", "desc"));
        assertThrows(PayzumValidationException.class, () -> client.payments().list(10, 0, "created_at", "sideways"));
    }

    @Test
    void createGuardsRejectInputTheApiWouldReject() {
        final PayzumClient client = client(new FakeTransport());

        assertThrows(PayzumValidationException.class, () -> client.payments().create(
                new PaymentsResource.CreatePaymentParams()
                        .priceAmount("49.99")
                        .priceCurrency("usd")
                        .payCurrency("all")
                        .pricingMode("direct")));

        assertThrows(PayzumValidationException.class, () -> client.payments().create(
                new PaymentsResource.CreatePaymentParams()
                        .priceAmount("49.99")
                        .priceCurrency("usd")
                        .payCurrency("all")
                        .pricingMode("drect")));

        for (final String amount : new String[] { "0", "0.00", "NaN", "Infinity", "-1", "1_000", "0x1p-2", "+1" }) {
            assertThrows(PayzumValidationException.class, () -> client.payments().create(
                    new PaymentsResource.CreatePaymentParams()
                            .priceAmount(amount)
                            .priceCurrency("usd")
                            .payCurrency("all")), amount);
        }

        assertThrows(PayzumValidationException.class, () -> client.payments().create(
                new PaymentsResource.CreatePaymentParams()
                        .priceAmount("1")
                        .priceCurrency("usd")
                        .payCurrency("all")
                        .ipnCallbackUrl("http://insecure.example/hook")));
    }

    @Test
    void emptyResponsesDecodeToAnEmptyMap() {
        final FakeTransport transport = new FakeTransport()
                .respond(new PayzumResponse(204, "", null));

        final Map<String, Object> body = client(transport).health();

        assertTrue(body.isEmpty());
    }

    @Test
    void nullResponseHeadersAreTolerated() {
        final PayzumResponse response = new PayzumResponse(200, "{}", null);

        assertNull(response.retryAfterSeconds());
        assertFalse(response.isIdempotentReplay());
    }

    @Test
    void retryAfterAcceptsOnlyNonNegativeIntegers() {
        assertEquals(42, new PayzumResponse(429, "{}", FakeTransport.headers("Retry-After", "42"))
                .retryAfterSeconds());
        assertNull(new PayzumResponse(429, "{}", FakeTransport.headers("Retry-After", "soon"))
                .retryAfterSeconds());
        assertNull(new PayzumResponse(429, "{}", FakeTransport.headers("Retry-After", "-5"))
                .retryAfterSeconds());
        assertTrue(new PayzumResponse(201, "{}", FakeTransport.headers("x-payzum-idempotent-replay", "true"))
                .isIdempotentReplay());
    }
}
