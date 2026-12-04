package com.payzum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ResourceTest {

    private static final String KEY = "k".repeat(64);

    private static PayzumClient client(final FakeTransport transport) {
        return new PayzumClient(
                new PayzumConfig(KEY, PayzumConfig.PRODUCTION, Duration.ofSeconds(2), 3),
                transport,
                duration -> {
                });
    }

    @Test
    void readsCurrenciesDetailedAndCaches() {
        final FakeTransport transport = new FakeTransport().respond(FakeTransport.json(200,
                "{\"currencies\":[],\"currencies_detailed\":[{\"code\":\"usdcmatic\",\"symbol\":\"usdc\","
                        + "\"chain\":\"matic\",\"min_amount_usd\":\"2\",\"decimals\":\"6\"}]}"));

        final PayzumClient client = client(transport);

        assertEquals(1, client.currencies().list().size());
        final Currency found = client.currencies().find("usdcmatic");

        assertNotNull(found);
        assertEquals("matic", found.network());
        assertEquals("usdc", found.symbol());
        assertEquals("2", found.minAmountUsd());
        assertEquals(1, client.currencies().onChain("matic").size());
        assertTrue(client.currencies().onChain("nope").isEmpty());
        assertNull(client.currencies().find("nope"));

        // Cached: the second call must not hit the transport.
        assertEquals(1, transport.calls.size());
        assertFalse(transport.calls.get(0).headers().containsKey("x-api-key"));

        client.currencies().invalidate();
        client.currencies().list();
        assertEquals(2, transport.calls.size());
    }

    @Test
    void mapsTheCamelCaseBuyerSurface() {
        final FakeTransport transport = new FakeTransport().respond(FakeTransport.json(200,
                "{\"id\":\"pzi_aaaaaaaaaaaaaaaaaaaaaaaa\",\"status\":\"overpaid\",\"payAmount\":\"49.99\","
                        + "\"payCurrency\":\"usdcmatic\",\"amountReceived\":\"50.00\",\"amountRemaining\":\"0\"}"));

        final BuyerInvoice invoice = client(transport).invoices().status("pzi_aaaaaaaaaaaaaaaaaaaaaaaa");

        assertEquals(PaymentStatus.FINISHED, invoice.status());
        assertEquals("49.99", invoice.payAmount());
        assertEquals("50.00", invoice.amountReceived());
        assertEquals("0", invoice.amountRemaining());
        assertEquals("pzi_aaaaaaaaaaaaaaaaaaaaaaaa", invoice.id());
        assertFalse(transport.calls.get(0).headers().containsKey("x-api-key"));
    }

    @Test
    void rejectsAMalformedInvoiceIdAndAnUnknownStatus() {
        final PayzumClient client = client(new FakeTransport());

        for (final String id : new String[] { "not-an-id", "pzi_short", "pzi_UPPERaaaaaaaaaaaaaaaaaaaa", null }) {
            assertThrows(PayzumValidationException.class, () -> client.invoices().status(id));
        }

        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.json(200, "{\"status\":\"teleported\"}"));

        assertThrows(PayzumUnknownStatusException.class, () ->
                client(transport).invoices().status("pzi_aaaaaaaaaaaaaaaaaaaaaaaa"));
    }

    @Test
    void parsesThePaginationEnvelope() {
        final FakeTransport transport = new FakeTransport().respond(FakeTransport.json(200,
                "{\"data\":[{\"payment_id\":\"pzi_a\"}],\"limit\":10,\"page\":0,\"pagesCount\":2,\"total\":2}"));

        final PaymentPage page = client(transport).payments().list();

        assertEquals(1, page.items().size());
        assertEquals(2, page.total());
        assertEquals(2, page.pagesCount());
        assertEquals(10, page.limit());
        assertEquals("pzi_a", page.items().get(0).paymentId());
    }

    @Test
    void readsAPaymentAndItsStatus() {
        final FakeTransport transport = new FakeTransport().respond(FakeTransport.json(200,
                "{\"payment_id\":\"pzi_x\",\"payment_status\":\"finished\",\"price_amount\":\"49.99\","
                        + "\"price_currency\":\"usd\",\"pay_currency\":\"usdcmatic\",\"actually_paid\":\"49.99\","
                        + "\"order_id\":\"123-efgh1234\",\"invoice_url\":\"https://checkout.example/x\",\"network\":\"matic\"}"));

        final Payment payment = client(transport).payments().get("123-efgh1234");

        assertEquals(PaymentStatus.FINISHED, payment.status());
        assertEquals("49.99", payment.priceAmount());
        assertEquals("usdcmatic", payment.payCurrency());
        assertEquals("49.99", payment.actuallyPaid());
        assertEquals("123-efgh1234", payment.orderId());
        assertEquals("matic", payment.network());
    }

    @Test
    void aPaymentStatusThisVersionDoesNotKnowIsNullNotGuessed() {
        final FakeTransport transport = new FakeTransport().respond(FakeTransport.json(200,
                "{\"payment_id\":\"pzi_x\",\"payment_status\":\"settled_by_magic\"}"));

        assertNull(client(transport).payments().get("x").status());
    }

    @Test
    void ratesArePublicAndValidated() {
        final FakeTransport transport = new FakeTransport()
                .respond(FakeTransport.json(200, "{\"estimated_amount\":\"1\"}"))
                .respond(FakeTransport.json(200, "{\"min_amount\":\"2\"}"));

        final PayzumClient client = client(transport);

        assertEquals("1", client.rates().estimate("49.99", "usd", "usdcmatic").get("estimated_amount"));
        assertEquals("2", client.rates().minAmount("usd", "usdcmatic").get("min_amount"));
        assertFalse(transport.calls.get(0).headers().containsKey("x-api-key"));

        assertThrows(PayzumValidationException.class, () -> client.rates().estimate("NaN", "usd", "usdcmatic"));
        assertThrows(PayzumValidationException.class, () -> client.rates().minAmount("", "usdcmatic"));
    }

    @Test
    void statusMappingIsStrictOnBothSurfaces() {
        assertEquals(PaymentStatus.FINISHED, PaymentStatus.fromMerchant("finished"));
        assertThrows(PayzumUnknownStatusException.class, () -> PaymentStatus.fromMerchant("unconfirmed"));
        assertThrows(PayzumUnknownStatusException.class, () -> PaymentStatus.fromMerchant("overpaid"));

        assertEquals(PaymentStatus.WAITING, PaymentStatus.fromBuyer("pending"));
        assertEquals(PaymentStatus.PARTIALLY_PAID, PaymentStatus.fromBuyer("partial"));
        assertEquals(PaymentStatus.FINISHED, PaymentStatus.fromBuyer("paid"));
        assertEquals(PaymentStatus.FINISHED, PaymentStatus.fromBuyer("overpaid"));
        assertEquals(PaymentStatus.FAILED, PaymentStatus.fromBuyer("cancelled"));
        assertThrows(PayzumUnknownStatusException.class, () -> PaymentStatus.fromBuyer("teleported"));
        assertThrows(PayzumUnknownStatusException.class, () -> PaymentStatus.fromBuyer(null));

        assertTrue(PaymentStatus.FINISHED.isPaid());
        assertFalse(PaymentStatus.PARTIALLY_PAID.isPaid());
        assertTrue(PaymentStatus.EXPIRED.isTerminal());
        assertFalse(PaymentStatus.WAITING.isTerminal());
        assertEquals("partially_paid", PaymentStatus.PARTIALLY_PAID.wire());
        assertEquals(5, PaymentStatus.all().size());
    }

    @Test
    void definesSixteenCodesWithExactlyThreeRetryable() {
        assertEquals(16, ErrorCodes.all().size());
        assertTrue(ErrorCodes.isRetryable(ErrorCodes.RATE_LIMIT_EXCEEDED));
        assertTrue(ErrorCodes.isRetryable(ErrorCodes.INTERNAL_ERROR));
        assertTrue(ErrorCodes.isRetryable(ErrorCodes.RATE_PROVIDER_DOWN));
        assertFalse(ErrorCodes.isRetryable(ErrorCodes.QUOTA_EXCEEDED));
        assertFalse(ErrorCodes.isKnown("SOMETHING_NEW"));
    }

    @Test
    void anApiErrorReportsItsCodeAndLegacySlug() {
        final PayzumApiException error =
                new PayzumApiException(404, ErrorCodes.PAYMENT_NOT_FOUND, "not found", "not_found", null);

        assertEquals("payzum: 404 PAYMENT_NOT_FOUND: not found", error.getMessage());
        assertTrue(error.isKnownCode());
        assertFalse(error.isRetryable());
        assertEquals("not_found", error.legacySlug());
        assertEquals("not found", error.serverMessage());
        assertNull(error.retryAfterSeconds());
    }

    @Test
    void thePageIgnoresRowsThatAreNotObjects() {
        final FakeTransport transport = new FakeTransport().respond(FakeTransport.json(200,
                "{\"data\":[{\"payment_id\":\"pzi_a\"},\"not-an-object\"],\"limit\":\"10\",\"pagesCount\":\"1\"}"));

        final PaymentPage page = client(transport).payments().list();

        assertEquals(1, page.items().size());
        assertEquals(1, page.pagesCount());
    }

    @Test
    void aNullParametersObjectIsRejected() {
        assertThrows(PayzumValidationException.class, () ->
                client(new FakeTransport()).payments().create(null));
    }

    @Test
    void aNonHttpsSuccessOrCancelUrlIsRejected() {
        final PayzumClient client = client(new FakeTransport());

        assertThrows(PayzumValidationException.class, () -> client.payments().create(
                new PaymentsResource.CreatePaymentParams()
                        .priceAmount("1").priceCurrency("usd").payCurrency("all")
                        .successUrl("ftp://insecure.example")));

        assertThrows(PayzumValidationException.class, () -> client.payments().create(
                new PaymentsResource.CreatePaymentParams()
                        .priceAmount("1").priceCurrency("usd").payCurrency("all")
                        .cancelUrl("not a url")));
    }

    @Test
    void theHealthProbeAndEmptyBodyAreHandled() {
        final FakeTransport transport = new FakeTransport()
                .respond(new PayzumResponse(204, "", null));

        final Map<String, Object> body = client(transport).health();

        assertTrue(body.isEmpty());
    }
}
