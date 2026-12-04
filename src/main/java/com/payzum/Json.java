package com.payzum;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * JSON that does not silently round money.
 *
 * <p>The payments surface returns monetary fields as JSON numbers, frozen for
 * NowPayments compatibility. Parsing them into {@code double} loses digits
 * ({@code 0.123456789012345678} becomes {@code 0.12345678901234568}) and even
 * {@code BigDecimal} re-formats the value. So this reader keeps every number as
 * the exact text that appeared between two separators, and the writer validates a
 * literal against a strict grammar before it is emitted unquoted.
 *
 * <p>Written by hand, and that is the point: this SDK ships with zero runtime
 * dependencies, so a merchant importing it does not inherit a serializer whose
 * number handling they would have to audit.
 */
public final class Json {

    /** A JSON number literal: no sign prefix other than '-', no whitespace, no underscores. */
    private static final Pattern DECIMAL =
            Pattern.compile("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");

    private Json() {
    }

    /**
     * Whether a string is a plain JSON number literal.
     *
     * @param value the candidate
     * @return true when it can be emitted as a JSON number
     */
    public static boolean isDecimal(final String value) {
        return value != null && DECIMAL.matcher(value).matches();
    }

    /**
     * Whether a string is a decimal literal greater than zero.
     *
     * <p>Decided on the mantissa, so {@code 0e10} is not mistaken for a positive
     * amount and its exponent digit is not counted as significant.
     *
     * @param value the candidate
     * @return true when the value is greater than zero
     */
    public static boolean isPositiveDecimal(final String value) {
        if (!isDecimal(value) || value.charAt(0) == '-') {
            return false;
        }

        final int exponent = indexOfExponent(value);
        final String mantissa = exponent >= 0 ? value.substring(0, exponent) : value;

        for (int index = 0; index < mantissa.length(); index++) {
            final char character = mantissa.charAt(index);
            if (character >= '1' && character <= '9') {
                return true;
            }
        }

        return false;
    }

    private static int indexOfExponent(final String value) {
        final int lower = value.indexOf('e');
        final int upper = value.indexOf('E');

        if (lower < 0) {
            return upper;
        }

        return upper < 0 ? lower : Math.min(lower, upper);
    }

    /**
     * Parse a JSON object, keeping every number as its exact source text.
     *
     * @param text the body the server sent
     * @return the top-level object, with numbers as {@link String}
     * @throws PayzumValidationException when the payload is not a JSON object
     */
    public static Map<String, Object> decode(final String text) {
        final Reader reader = new Reader(text);
        final Object value = reader.readValue();

        reader.skipWhitespace();
        if (!reader.atEnd()) {
            throw new PayzumValidationException("response", "malformed JSON in API response: trailing content");
        }

        if (!(value instanceof Map)) {
            throw new PayzumValidationException(
                    "response", "malformed JSON in API response: expected an object");
        }

        @SuppressWarnings("unchecked")
        final Map<String, Object> object = (Map<String, Object>) value;
        return object;
    }

    /**
     * Encode a flat payload, emitting the named fields as JSON numbers with every
     * supplied digit.
     *
     * @param payload       flat key/value pairs; strings, numbers, booleans and nulls only
     * @param numericFields keys whose string values must land unquoted
     * @return the request body
     * @throws PayzumValidationException when a value cannot be emitted safely
     */
    public static String encodeExact(final Map<String, Object> payload, final String... numericFields) {
        final Map<String, String> numeric = new LinkedHashMap<>();
        if (numericFields != null) {
            for (final String field : numericFields) {
                numeric.put(field, field);
            }
        }

        final StringBuilder builder = new StringBuilder(128);
        builder.append('{');

        boolean first = true;

        for (final Map.Entry<String, Object> entry : payload.entrySet()) {
            if (entry.getValue() instanceof Map || entry.getValue() instanceof List) {
                // A nested object would make "unquote exactly this field"
                // ambiguous, and the create body is flat.
                throw new PayzumValidationException(
                        "payload", "field \"" + entry.getKey() + "\" is a container");
            }

            if (!first) {
                builder.append(',');
            }

            first = false;
            appendString(builder, entry.getKey());
            builder.append(':');

            final Object value = entry.getValue();
            final boolean isNumericField = numeric.containsKey(entry.getKey());

            if (value == null) {
                builder.append("null");
            } else if (value instanceof Boolean) {
                builder.append(((Boolean) value) ? "true" : "false");
            } else if (value instanceof String) {
                final String text = (String) value;

                if (isNumericField) {
                    if (!isDecimal(text)) {
                        throw new PayzumValidationException(
                                entry.getKey(), "\"" + text + "\" is not a plain decimal number");
                    }

                    builder.append(text);
                } else {
                    appendString(builder, text);
                }
            } else if (isNumericField && (value instanceof Number)) {
                builder.append(value);
            } else {
                throw new PayzumValidationException(
                        "payload",
                        "field \"" + entry.getKey() + "\" is a "
                                + value.getClass().getSimpleName() + ", which cannot be encoded safely");
            }
        }

        builder.append('}');
        return builder.toString();
    }

    private static void appendString(final StringBuilder builder, final String value) {
        builder.append('"');

        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);

            switch (character) {
                case '"':
                    builder.append("\\\"");
                    break;
                case '\\':
                    builder.append("\\\\");
                    break;
                case '\b':
                    builder.append("\\b");
                    break;
                case '\f':
                    builder.append("\\f");
                    break;
                case '\n':
                    builder.append("\\n");
                    break;
                case '\r':
                    builder.append("\\r");
                    break;
                case '\t':
                    builder.append("\\t");
                    break;
                default:
                    if (character < ' ') {
                        builder.append(String.format("\\u%04x", (int) character));
                    } else {
                        builder.append(character);
                    }
                    break;
            }
        }

        builder.append('"');
    }

    /** A recursive-descent reader that keeps numbers as text. */
    private static final class Reader {

        private final String text;
        private int index;

        Reader(final String text) {
            this.text = text == null ? "" : text;
        }

        boolean atEnd() {
            return index >= text.length();
        }

        void skipWhitespace() {
            while (index < text.length()) {
                final char character = text.charAt(index);
                if (character != ' ' && character != '\t' && character != '\n' && character != '\r') {
                    return;
                }
                index++;
            }
        }

        Object readValue() {
            skipWhitespace();

            if (atEnd()) {
                throw malformed("unexpected end of input");
            }

            final char character = text.charAt(index);

            switch (character) {
                case '{':
                    return readObject();
                case '[':
                    return readArray();
                case '"':
                    return readString();
                case 't':
                    expect("true");
                    return Boolean.TRUE;
                case 'f':
                    expect("false");
                    return Boolean.FALSE;
                case 'n':
                    expect("null");
                    return null;
                default:
                    if (character == '-' || (character >= '0' && character <= '9')) {
                        return readNumber();
                    }
                    throw malformed("unexpected character '" + character + "'");
            }
        }

        private Map<String, Object> readObject() {
            final Map<String, Object> result = new LinkedHashMap<>();
            index++;
            skipWhitespace();

            if (peek() == '}') {
                index++;
                return result;
            }

            while (true) {
                skipWhitespace();

                if (peek() != '"') {
                    throw malformed("expected a property name");
                }

                final String key = readString();
                skipWhitespace();
                expectAt(':');
                result.put(key, readValue());
                skipWhitespace();

                final char next = peek();
                if (next == ',') {
                    index++;
                    continue;
                }
                if (next == '}') {
                    index++;
                    return result;
                }

                throw malformed("expected ',' or '}'");
            }
        }

        private List<Object> readArray() {
            final List<Object> result = new ArrayList<>();
            index++;
            skipWhitespace();

            if (peek() == ']') {
                index++;
                return result;
            }

            while (true) {
                result.add(readValue());
                skipWhitespace();

                final char next = peek();
                if (next == ',') {
                    index++;
                    continue;
                }
                if (next == ']') {
                    index++;
                    return result;
                }

                throw malformed("expected ',' or ']'");
            }
        }

        private String readString() {
            index++;
            final StringBuilder builder = new StringBuilder();

            while (true) {
                if (atEnd()) {
                    throw malformed("unterminated string");
                }

                final char character = text.charAt(index++);

                if (character == '"') {
                    return builder.toString();
                }

                if (character != '\\') {
                    builder.append(character);
                    continue;
                }

                if (atEnd()) {
                    throw malformed("unterminated escape");
                }

                final char escaped = text.charAt(index++);
                switch (escaped) {
                    case '"':
                    case '\\':
                    case '/':
                        builder.append(escaped);
                        break;
                    case 'b':
                        builder.append('\b');
                        break;
                    case 'f':
                        builder.append('\f');
                        break;
                    case 'n':
                        builder.append('\n');
                        break;
                    case 'r':
                        builder.append('\r');
                        break;
                    case 't':
                        builder.append('\t');
                        break;
                    case 'u':
                        if (index + 4 > text.length()) {
                            throw malformed("truncated unicode escape");
                        }
                        builder.append((char) Integer.parseInt(text.substring(index, index + 4), 16));
                        index += 4;
                        break;
                    default:
                        throw malformed("unknown escape '\\" + escaped + "'");
                }
            }
        }

        /** The literal text of the number, never a parsed value. */
        private String readNumber() {
            final int start = index;

            if (peek() == '-') {
                index++;
            }

            while (!atEnd() && isDigit(text.charAt(index))) {
                index++;
            }

            if (!atEnd() && text.charAt(index) == '.') {
                index++;
                while (!atEnd() && isDigit(text.charAt(index))) {
                    index++;
                }
            }

            if (!atEnd() && (text.charAt(index) == 'e' || text.charAt(index) == 'E')) {
                index++;

                if (!atEnd() && (text.charAt(index) == '+' || text.charAt(index) == '-')) {
                    index++;
                }

                while (!atEnd() && isDigit(text.charAt(index))) {
                    index++;
                }
            }

            final String literal = text.substring(start, index);

            if (!isDecimal(literal)) {
                throw malformed("'" + literal + "' is not a JSON number");
            }

            return literal;
        }

        private static boolean isDigit(final char character) {
            return character >= '0' && character <= '9';
        }

        private char peek() {
            if (atEnd()) {
                throw malformed("unexpected end of input");
            }
            return text.charAt(index);
        }

        private void expect(final String literal) {
            if (!text.startsWith(literal, index)) {
                throw malformed("expected '" + literal + "'");
            }
            index += literal.length();
        }

        private void expectAt(final char expected) {
            if (peek() != expected) {
                throw malformed("expected '" + expected + "'");
            }
            index++;
        }

        private PayzumValidationException malformed(final String detail) {
            return new PayzumValidationException(
                    "response", "malformed JSON in API response: " + detail + " at offset " + index);
        }
    }
}
