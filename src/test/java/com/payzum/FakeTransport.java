package com.payzum;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Records requests and replays a scripted response queue. */
final class FakeTransport implements PayzumTransport {

    private final List<PayzumResponse> responses = new ArrayList<>();

    private final List<RuntimeException> errors = new ArrayList<>();

    final List<PayzumRequest> calls = new ArrayList<>();

    FakeTransport respond(final PayzumResponse response) {
        responses.add(response);
        return this;
    }

    FakeTransport fail(final RuntimeException error) {
        errors.add(error);
        return this;
    }

    @Override
    public PayzumResponse send(final PayzumRequest request) {
        calls.add(request);

        final int index = calls.size() - 1;

        if (index < errors.size() && errors.get(index) != null) {
            throw errors.get(index);
        }

        return index < responses.size() ? responses.get(index) : new PayzumResponse(200, "{}", null);
    }

    static PayzumResponse json(final int status, final String body) {
        return new PayzumResponse(status, body, null);
    }

    static PayzumResponse error(final int status, final String code) {
        return error(status, code, null);
    }

    static PayzumResponse error(final int status, final String code, final Map<String, String> headers) {
        return new PayzumResponse(
                status,
                "{\"statusCode\":" + status + ",\"code\":\"" + code + "\",\"message\":\"x\"}",
                headers);
    }

    static PayzumResponse created(final String id) {
        return new PayzumResponse(
                201,
                "{\"payment_id\":\"" + id + "\",\"payment_status\":\"waiting\","
                        + "\"invoice_url\":\"https://checkout.example/" + id + "\",\"pay_currency\":null}",
                null);
    }

    static Map<String, String> headers(final String name, final String value) {
        final Map<String, String> headers = new LinkedHashMap<>();
        headers.put(name, value);
        return headers;
    }
}
