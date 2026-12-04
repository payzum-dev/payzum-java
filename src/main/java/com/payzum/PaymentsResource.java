package com.payzum;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

/** Invoices on the merchant surface. */
public final class PaymentsResource {

    private final PayzumClient client;

    PaymentsResource(final PayzumClient client) {
        this.client = client;
    }

    /**
     * Create an invoice.
     *
     * @param parameters the invoice to create
     * @return the created invoice
     * @throws PayzumValidationException when the input cannot work
     * @throws PayzumApiException        when the API rejects the request
     */
    public Payment create(final CreatePaymentParams parameters) {
        if (parameters == null) {
            throw new PayzumValidationException("parameters", "is required");
        }

        final String pricingMode = parameters.pricingMode() == null ? "fiat" : parameters.pricingMode();

        if (!pricingMode.equals("fiat") && !pricingMode.equals("direct")) {
            throw new PayzumValidationException("pricingMode", "must be \"fiat\" or \"direct\"");
        }

        // The API rejects this combination with INVALID_REQUEST; catching it here
        // saves a round trip and names the problem plainly.
        if (pricingMode.equals("direct") && "all".equals(parameters.payCurrency())) {
            throw new PayzumValidationException(
                    "payCurrency", "pricing_mode \"direct\" cannot be combined with pay_currency \"all\"");
        }

        requirePositiveAmount(parameters.priceAmount());

        if (parameters.priceCurrency() == null || parameters.priceCurrency().isEmpty()) {
            throw new PayzumValidationException("priceCurrency", "is required");
        }

        if (parameters.payCurrency() == null || parameters.payCurrency().isEmpty()) {
            throw new PayzumValidationException("payCurrency", "is required");
        }

        requireHttps("ipnCallbackUrl", parameters.ipnCallbackUrl());
        requireHttps("successUrl", parameters.successUrl());
        requireHttps("cancelUrl", parameters.cancelUrl());

        final Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("price_amount", parameters.priceAmount());
        payload.put("price_currency", parameters.priceCurrency());
        payload.put("pay_currency", parameters.payCurrency());
        payload.put("pricing_mode", pricingMode);

        putIfPresent(payload, "order_id", parameters.orderId());
        putIfPresent(payload, "order_description", parameters.orderDescription());
        putIfPresent(payload, "network", parameters.network());
        putIfPresent(payload, "ipn_callback_url", parameters.ipnCallbackUrl());
        putIfPresent(payload, "success_url", parameters.successUrl());
        putIfPresent(payload, "cancel_url", parameters.cancelUrl());

        return new Payment(client.createPayment(payload, parameters.idempotencyKey()));
    }

    /**
     * Read one invoice by Payzum {@code payment_id} or by your own {@code order_id}.
     *
     * @param idOrOrderId either identifier
     * @return the invoice
     */
    public Payment get(final String idOrOrderId) {
        if (idOrOrderId == null || idOrOrderId.isEmpty()) {
            throw new PayzumValidationException("idOrOrderID", "is required");
        }

        final PayzumClient.RequestOptions options = new PayzumClient.RequestOptions();
        options.method = "GET";
        options.path = "/v1/payment/" + encodePath(idOrOrderId);

        return new Payment(client.send(options));
    }

    /**
     * List invoices, newest first by default.
     *
     * <p>The arguments are validated strictly, because the server silently falls
     * back to {@code created_at} for an unrecognised {@code sortBy} — which turns a
     * typo into quietly wrong ordering.
     *
     * @param limit   page size, 1–100
     * @param page    zero-based page index
     * @param sortBy  {@code created_at} or {@code updated_at}
     * @param orderBy {@code asc} or {@code desc}
     * @return one page of invoices
     */
    public PaymentPage list(final int limit, final int page, final String sortBy, final String orderBy) {
        if (limit < 1 || limit > 100) {
            throw new PayzumValidationException("limit", "must be between 1 and 100");
        }

        if (page < 0) {
            throw new PayzumValidationException("page", "is zero-based and cannot be negative");
        }

        if (!"created_at".equals(sortBy) && !"updated_at".equals(sortBy)) {
            throw new PayzumValidationException("sortBy", "must be \"created_at\" or \"updated_at\"");
        }

        if (!"asc".equals(orderBy) && !"desc".equals(orderBy)) {
            throw new PayzumValidationException("orderBy", "must be \"asc\" or \"desc\"");
        }

        final PayzumClient.RequestOptions options = new PayzumClient.RequestOptions();
        options.method = "GET";
        options.path = "/v1/payment";
        options.query = new LinkedHashMap<>();
        options.query.put("limit", Integer.toString(limit));
        options.query.put("page", Integer.toString(page));
        options.query.put("sortBy", sortBy);
        options.query.put("orderBy", orderBy);

        return new PaymentPage(client.send(options));
    }

    /**
     * List invoices with the API defaults: 10 per page, newest first.
     *
     * @return one page of invoices
     */
    public PaymentPage list() {
        return list(10, 0, "created_at", "desc");
    }

    private static void requirePositiveAmount(final String amount) {
        if (amount == null || amount.isEmpty()) {
            throw new PayzumValidationException("priceAmount", "is required");
        }

        if (!Json.isPositiveDecimal(amount)) {
            throw new PayzumValidationException("priceAmount", "must be a positive decimal string");
        }
    }

    private static void requireHttps(final String field, final String value) {
        if (value == null || value.isEmpty()) {
            return;
        }

        final URI uri;

        try {
            uri = URI.create(value);
        } catch (final IllegalArgumentException exception) {
            throw new PayzumValidationException(field, "must be an absolute https URL");
        }

        if (!uri.isAbsolute() || !"https".equalsIgnoreCase(uri.getScheme())) {
            throw new PayzumValidationException(field, "must be an absolute https URL");
        }
    }

    private static void putIfPresent(final Map<String, Object> payload, final String key, final String value) {
        if (value != null && !value.isEmpty()) {
            payload.put(key, value);
        }
    }

    private static String encodePath(final String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
    }

    /**
     * The input to {@link #create(CreatePaymentParams)}.
     */
    public static final class CreatePaymentParams {

        private String priceAmount;

        private String priceCurrency;

        private String payCurrency;

        private String pricingMode = "fiat";

        private String orderId;

        private String orderDescription;

        private String network;

        private String ipnCallbackUrl;

        private String successUrl;

        private String cancelUrl;

        private String idempotencyKey;

        /**
         * The price, as a decimal string: nothing is rounded on the way in.
         *
         * @param value the amount
         * @return this builder
         */
        public CreatePaymentParams priceAmount(final String value) {
            this.priceAmount = value;
            return this;
        }

        /**
         * The price currency, for example {@code usd}.
         *
         * @param value the currency
         * @return this builder
         */
        public CreatePaymentParams priceCurrency(final String value) {
            this.priceCurrency = value;
            return this;
        }

        /**
         * An NP code ({@code usdttrc20}), a bare symbol combined with
         * {@link #network(String)}, or {@code all} to let the buyer pick.
         *
         * @param value the asset
         * @return this builder
         */
        public CreatePaymentParams payCurrency(final String value) {
            this.payCurrency = value;
            return this;
        }

        /**
         * {@code fiat} (default) or {@code direct}.
         *
         * @param value the mode
         * @return this builder
         */
        public CreatePaymentParams pricingMode(final String value) {
            this.pricingMode = value;
            return this;
        }

        /**
         * Your reference, echoed back in the invoice and the notification.
         *
         * @param value the reference
         * @return this builder
         */
        public CreatePaymentParams orderId(final String value) {
            this.orderId = value;
            return this;
        }

        /**
         * Shown on the hosted checkout.
         *
         * @param value the description
         * @return this builder
         */
        public CreatePaymentParams orderDescription(final String value) {
            this.orderDescription = value;
            return this;
        }

        /**
         * The chain, when {@link #payCurrency(String)} is a bare symbol.
         *
         * @param value the network
         * @return this builder
         */
        public CreatePaymentParams network(final String value) {
            this.network = value;
            return this;
        }

        /**
         * Where this invoice's notifications go. Overrides the dashboard webhook.
         *
         * @param value the absolute https URL
         * @return this builder
         */
        public CreatePaymentParams ipnCallbackUrl(final String value) {
            this.ipnCallbackUrl = value;
            return this;
        }

        /**
         * Where the buyer lands after paying.
         *
         * @param value the absolute https URL
         * @return this builder
         */
        public CreatePaymentParams successUrl(final String value) {
            this.successUrl = value;
            return this;
        }

        /**
         * Where the buyer lands on cancel.
         *
         * @param value the absolute https URL
         * @return this builder
         */
        public CreatePaymentParams cancelUrl(final String value) {
            this.cancelUrl = value;
            return this;
        }

        /**
         * Supplying one makes a retry safe. Without one, a create is never retried.
         *
         * @param value the key, 1–255 characters
         * @return this builder
         */
        public CreatePaymentParams idempotencyKey(final String value) {
            this.idempotencyKey = value;
            return this;
        }

        /**
         * The price amount.
         *
         * @return the amount
         */
        public String priceAmount() {
            return priceAmount;
        }

        /**
         * The price currency.
         *
         * @return the currency
         */
        public String priceCurrency() {
            return priceCurrency;
        }

        /**
         * The asset to pay.
         *
         * @return the asset
         */
        public String payCurrency() {
            return payCurrency;
        }

        /**
         * The pricing mode.
         *
         * @return the mode
         */
        public String pricingMode() {
            return pricingMode;
        }

        /**
         * Your reference.
         *
         * @return the reference
         */
        public String orderId() {
            return orderId;
        }

        /**
         * The description.
         *
         * @return the description
         */
        public String orderDescription() {
            return orderDescription;
        }

        /**
         * The chain.
         *
         * @return the network
         */
        public String network() {
            return network;
        }

        /**
         * The notification URL.
         *
         * @return the URL
         */
        public String ipnCallbackUrl() {
            return ipnCallbackUrl;
        }

        /**
         * The success URL.
         *
         * @return the URL
         */
        public String successUrl() {
            return successUrl;
        }

        /**
         * The cancel URL.
         *
         * @return the URL
         */
        public String cancelUrl() {
            return cancelUrl;
        }

        /**
         * The idempotency key.
         *
         * @return the key
         */
        public String idempotencyKey() {
            return idempotencyKey;
        }
    }
}
