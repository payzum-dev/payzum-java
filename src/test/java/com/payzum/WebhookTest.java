package com.payzum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WebhookTest {

    private static final String SECRET = "test_secret_for_the_java_suite";

    private static final Instant NOW = Instant.ofEpochSecond(1_788_000_000L);

    private static String sign(final String body, final boolean sha512) {
        try {
            final javax.crypto.Mac mac = javax.crypto.Mac.getInstance(sha512 ? "HmacSHA512" : "HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    SECRET.getBytes(java.nio.charset.StandardCharsets.UTF_8), mac.getAlgorithm()));

            final byte[] digest = mac.doFinal(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            final StringBuilder hex = new StringBuilder(digest.length * 2);

            for (final byte value : digest) {
                hex.append(String.format("%02x", value));
            }

            return hex.toString();
        } catch (final java.security.GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Map<String, String> withHeader(final String name, final String value) {
        return FakeTransport.headers(name, value);
    }

    private static String ipnBody(final long eventAt, final String eventId) {
        return "{\"payment_id\":\"pzi_x\",\"payment_status\":\"finished\",\"price_amount\":\"49.99\","
                + "\"event_at\":" + eventAt + ",\"event_id\":\"" + eventId + "\"}";
    }

    @Test
    void verifiesAPaymentIpnAndDecodesIt() {
        final String body = ipnBody(NOW.getEpochSecond(), "ipn_a");
        final WebhookVerifier verifier = new WebhookVerifier(SECRET);

        final Map<String, Object> payload = verifier.verifyPaymentIpn(
                body, withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, sign(body, true)), NOW);

        assertEquals("finished", payload.get("payment_status"));
        assertEquals("49.99", payload.get("price_amount"));
    }

    @Test
    void verifiesAMassPayoutWithItsOwnAlgorithmAndHeader() {
        final String body = "{\"eventAt\":" + NOW.getEpochSecond() + ",\"eventId\":\"mpe_a\",\"status\":\"finished\"}";
        final WebhookVerifier verifier = new WebhookVerifier(SECRET);

        final Map<String, Object> payload = verifier.verifyMassPayout(
                body, withHeader(WebhookVerifier.MASS_PAYOUT_HEADER, sign(body, false)), NOW);

        assertEquals("finished", payload.get("status"));
    }

    @Test
    void verifiesACoinPaymentsIpnAndParsesTheForm() {
        final String body = "ipn_version=1.0&ipn_id=cp_a&status=100";
        final WebhookVerifier verifier = new WebhookVerifier(SECRET);

        final Map<String, String> fields = verifier.verifyCoinPaymentsIpn(
                body, withHeader(WebhookVerifier.COINPAYMENTS_HEADER, sign(body, true)));

        assertEquals("1.0", fields.get("ipn_version"));
        assertEquals("cp_a", fields.get("ipn_id"));
    }

    @Test
    void aMassPayoutHeaderDoesNotSatisfyAPaymentIpn() {
        final String body = ipnBody(NOW.getEpochSecond(), "ipn_a");

        final PayzumSignatureException error = assertThrows(PayzumSignatureException.class, () ->
                new WebhookVerifier(SECRET).verifyPaymentIpn(
                        body, withHeader(WebhookVerifier.MASS_PAYOUT_HEADER, sign(body, true)), NOW));

        assertEquals(PayzumSignatureException.MISSING_HEADER, error.reason());
    }

    @Test
    void aSha256SignatureDoesNotSatisfyTheSha512Verifier() {
        final String body = ipnBody(NOW.getEpochSecond(), "ipn_a");

        assertThrows(PayzumSignatureException.class, () ->
                new WebhookVerifier(SECRET).verifyPaymentIpn(
                        body, withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, sign(body, false)), NOW));
    }

    @Test
    void everyHeaderSpellingIsAccepted() {
        final String body = ipnBody(NOW.getEpochSecond(), "ipn_a");
        final String signature = sign(body, true);

        for (final String spelling : new String[] {
            "X-NowPayments-Sig", "x-nowpayments-sig", "HTTP_X_NOWPAYMENTS_SIG",
        }) {
            new WebhookVerifier(SECRET).verifyPaymentIpn(body, withHeader(spelling, signature), NOW);
        }
    }

    @Test
    void uppercaseHexIsAccepted() {
        final String body = ipnBody(NOW.getEpochSecond(), "ipn_a");

        new WebhookVerifier(SECRET).verifyPaymentIpn(
                body, withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, sign(body, true).toUpperCase(java.util.Locale.ROOT)), NOW);
    }

    @Test
    void aHeaderThatDisagreesWithTheSignedEventIdIsRejected() {
        final String body = ipnBody(NOW.getEpochSecond(), "ipn_signed");
        final java.util.Map<String, String> headers = withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, sign(body, true));
        headers.put(WebhookVerifier.EVENT_ID_HEADER, "ipn_forged");

        final PayzumSignatureException error = assertThrows(PayzumSignatureException.class, () ->
                new WebhookVerifier(SECRET).verifyPaymentIpn(body, headers, NOW));

        assertEquals(PayzumSignatureException.BAD_SIGNATURE, error.reason());
    }

    @Test
    void theSignedEventIdIsReadFromAnyOfTheThreeFieldNames() {
        assertEquals("a", WebhookVerifier.eventIdFromPayload(java.util.Collections.singletonMap("event_id", "a")));
        assertEquals("b", WebhookVerifier.eventIdFromPayload(java.util.Collections.singletonMap("eventId", "b")));
        assertEquals("c", WebhookVerifier.eventIdFromPayload(java.util.Collections.singletonMap("ipn_id", "c")));
        assertNull(WebhookVerifier.eventIdFromPayload(java.util.Collections.emptyMap()));
    }

    @Test
    void fiveEventTypesAreTypedIncludingTheSecurityOnes() {
        assertEquals(5, WebhookVerifier.IPN_EVENT_TYPES.size());
        assertTrue(WebhookVerifier.isIpnEventType("wrong_token_received"));
        assertTrue(WebhookVerifier.isIpnEventType("suspicious_token_received"));
        assertFalse(WebhookVerifier.isIpnEventType("invoice.partial"));
        assertFalse(WebhookVerifier.isIpnEventType(null));
    }

    @Test
    void anEmptySecretOrAFlatWindowIsRejected() {
        assertThrows(PayzumSignatureException.class, () -> new WebhookVerifier(""));
        assertThrows(PayzumSignatureException.class, () -> new WebhookVerifier(null));
        assertThrows(PayzumSignatureException.class, () -> new WebhookVerifier("secret", 0));
    }

    @Test
    void aStaleOrFutureEventIsRejected() {
        final String stale = ipnBody(NOW.getEpochSecond() - 700, "ipn_a");
        final String future = ipnBody(NOW.getEpochSecond() + 700, "ipn_b");
        final WebhookVerifier verifier = new WebhookVerifier(SECRET);

        assertEquals(PayzumSignatureException.STALE_EVENT, assertThrows(PayzumSignatureException.class, () ->
                verifier.verifyPaymentIpn(stale, withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, sign(stale, true)), NOW))
                .reason());

        assertEquals(PayzumSignatureException.STALE_EVENT, assertThrows(PayzumSignatureException.class, () ->
                verifier.verifyPaymentIpn(future, withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, sign(future, true)), NOW))
                .reason());
    }

    @Test
    void aPayloadWithoutATimestampIsMalformed() {
        final String body = "{\"payment_status\":\"finished\"}";

        assertEquals(PayzumSignatureException.MALFORMED_PAYLOAD, assertThrows(PayzumSignatureException.class, () ->
                new WebhookVerifier(SECRET).verifyPaymentIpn(
                        body, withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, sign(body, true)), NOW)).reason());

        final String unparseable = "{\"payment_status\":\"finished\",\"event_at\":\"soon\"}";

        assertEquals(PayzumSignatureException.MALFORMED_PAYLOAD, assertThrows(PayzumSignatureException.class, () ->
                new WebhookVerifier(SECRET).verifyPaymentIpn(
                        unparseable, withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, sign(unparseable, true)), NOW)).reason());

        final String negative = "{\"payment_status\":\"finished\",\"event_at\":-1}";

        assertEquals(PayzumSignatureException.MALFORMED_PAYLOAD, assertThrows(PayzumSignatureException.class, () ->
                new WebhookVerifier(SECRET).verifyPaymentIpn(
                        negative, withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, sign(negative, true)), NOW)).reason());
    }

    @Test
    void aTruncatedOrNonHexSignatureIsRejected() {
        final String body = ipnBody(NOW.getEpochSecond(), "ipn_a");
        final WebhookVerifier verifier = new WebhookVerifier(SECRET);

        assertEquals(PayzumSignatureException.BAD_SIGNATURE, assertThrows(PayzumSignatureException.class, () ->
                verifier.verifyPaymentIpn(body, withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, "abcd"), NOW)).reason());

        assertEquals(PayzumSignatureException.BAD_SIGNATURE, assertThrows(PayzumSignatureException.class, () ->
                verifier.verifyPaymentIpn(body,
                        withHeader(WebhookVerifier.PAYMENT_IPN_HEADER, "z".repeat(128)), NOW)).reason());
    }

    @Test
    void theEventIdHeaderIsReadCaseInsensitively() {
        assertEquals("ipn_abc", WebhookVerifier.eventId(withHeader("X-Payzum-Event-Id", "ipn_abc")));
        assertNull(WebhookVerifier.eventId(null));
        assertNull(WebhookVerifier.eventId(java.util.Collections.emptyMap()));
    }
}
