package com.payzum;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JsonTest {

    @Test
    void keepsEveryDigitWhenDecoding() {
        final Map<String, Object> decoded =
                Json.decode("{\"pay_amount\":0.123456789012345678,\"actually_paid\":12345678901234567890}");

        assertEquals("0.123456789012345678", decoded.get("pay_amount"));
        assertEquals("12345678901234567890", decoded.get("actually_paid"));
    }

    @Test
    void leavesDigitsInsideStringsAlone() {
        final Map<String, Object> decoded =
                Json.decode("{\"order_id\":\"ORDER-12345\",\"desc\":\"say \\\"42\\\" now\",\"amount\":1.5}");

        assertEquals("ORDER-12345", decoded.get("order_id"));
        assertEquals("say \"42\" now", decoded.get("desc"));
        assertEquals("1.5", decoded.get("amount"));
    }

    @Test
    void keepsNestedNumbersExact() {
        final Map<String, Object> decoded = Json.decode("{\"data\":[{\"amount\":0.1}],\"meta\":{\"total\":3}}");

        @SuppressWarnings("unchecked")
        final List<Object> rows = (List<Object>) decoded.get("data");
        @SuppressWarnings("unchecked")
        final Map<String, Object> first = (Map<String, Object>) rows.get(0);

        assertEquals("0.1", first.get("amount"));

        @SuppressWarnings("unchecked")
        final Map<String, Object> meta = (Map<String, Object>) decoded.get("meta");

        assertEquals("3", meta.get("total"));
    }

    @Test
    void decodesEscapesAndUnicode() {
        final Map<String, Object> decoded = Json.decode("{\"text\":\"tab\\there \\u00e9\"}");

        assertEquals("tab\there é", decoded.get("text"));
    }

    @Test
    void rejectsMalformedInput() {
        assertThrows(PayzumValidationException.class, () -> Json.decode(""));
        assertThrows(PayzumValidationException.class, () -> Json.decode("{"));
        assertThrows(PayzumValidationException.class, () -> Json.decode("[1,2]"));
        assertThrows(PayzumValidationException.class, () -> Json.decode("null"));
        assertThrows(PayzumValidationException.class, () -> Json.decode("{} trailing"));
        assertThrows(PayzumValidationException.class, () -> Json.decode("{\"a\":01}"));
        assertThrows(PayzumValidationException.class, () -> Json.decode("{\"a\" 1}"));
        assertThrows(PayzumValidationException.class, () -> Json.decode("{" + "\"a\":\"unterminated}"));
    }

    @Test
    void encodesTheNamedFieldAsAnExactNumberOnly() {
        final Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("price_amount", "0.123456789012345678");
        payload.put("order_id", "ORDER-49.99");

        final String body = Json.encodeExact(payload, "price_amount");

        assertTrue(body.contains("\"price_amount\":0.123456789012345678"), body);
        assertFalse(body.contains("\"price_amount\":\""), body);
        assertTrue(body.contains("\"order_id\":\"ORDER-49.99\""), body);
    }

    @Test
    void refusesAnythingThatIsNotAPlainDecimal() {
        for (final String amount : new String[] {
            "1,\"admin\":true", "1 ", "1_000", "0x1p-2", "NaN", "Infinity", "+1", "",
        }) {
            final Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("price_amount", amount);

            assertThrows(PayzumValidationException.class, () -> Json.encodeExact(payload, "price_amount"), amount);
        }
    }

    @Test
    void refusesAContainerBecauseUnquotingWouldBeAmbiguous() {
        final Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("metadata", new LinkedHashMap<String, Object>());

        assertThrows(PayzumValidationException.class, () -> Json.encodeExact(payload));
    }

    @Test
    void escapesStringsAndStaysValidJson() {
        final Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("note", "line\nbreak \"quoted\" \u0001");

        final String body = Json.encodeExact(payload);

        assertTrue(body.contains("line\\nbreak \\\"quoted\\\""), body);
        assertEquals("line\nbreak \"quoted\" \u0001", Json.decode(body).get("note"));
    }

    @Test
    void encodesBooleansAndNulls() {
        final Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("a", Boolean.TRUE);
        payload.put("b", null);

        assertEquals("{\"a\":true,\"b\":null}", Json.encodeExact(payload));
    }

    @Test
    void emitsNumbersForNumericFieldsGivenAsNumbers() {
        final Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("price_amount", 4999);

        assertTrue(Json.encodeExact(payload, "price_amount").contains("\"price_amount\":4999"));
    }

    @Test
    void refusesATypeItCannotEncodeSafely() {
        final Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("when", java.time.Instant.EPOCH);

        assertThrows(PayzumValidationException.class, () -> Json.encodeExact(payload));
    }

    @Test
    void decimalGrammarIsStrict() {
        assertTrue(Json.isDecimal("0"));
        assertTrue(Json.isDecimal("-1.5"));
        assertTrue(Json.isDecimal("1e-3"));
        assertFalse(Json.isDecimal("0123"));
        assertFalse(Json.isDecimal("1."));
        assertFalse(Json.isDecimal(".5"));
        assertFalse(Json.isDecimal(null));
    }

    @Test
    void positivityIsDecidedOnTheMantissa() {
        assertFalse(Json.isPositiveDecimal("0"));
        assertFalse(Json.isPositiveDecimal("0.0"));
        assertFalse(Json.isPositiveDecimal("0e10"));
        assertFalse(Json.isPositiveDecimal("-1"));
        assertTrue(Json.isPositiveDecimal("49.99"));
        assertTrue(Json.isPositiveDecimal("0.1E5"));
    }

    @Test
    void aNullDocumentIsEmpty() {
        assertTrue(Json.decode("{}").isEmpty());
    }

    @Test
    void decodingNullStringIsRejected() {
        assertThrows(PayzumValidationException.class, () -> Json.decode(null));
        assertNull(Json.decode("{\"a\":null}").get("a"));
    }
}
