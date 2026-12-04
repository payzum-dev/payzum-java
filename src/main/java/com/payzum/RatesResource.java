package com.payzum;

import java.util.LinkedHashMap;
import java.util.Map;

/** The public estimate and minimum-amount endpoints. */
public final class RatesResource {

    private final PayzumClient client;

    RatesResource(final PayzumClient client) {
        this.client = client;
    }

    /**
     * Convert an amount between two currencies.
     *
     * @param amount       the amount, as a decimal string
     * @param currencyFrom the source currency
     * @param currencyTo   the target asset
     * @return the estimate, including {@code min_amount_usd} and {@code below_minimum}
     */
    public Map<String, Object> estimate(final String amount, final String currencyFrom, final String currencyTo) {
        if (!Json.isPositiveDecimal(amount)) {
            throw new PayzumValidationException("amount", "must be a positive decimal string");
        }

        requireCurrencies(currencyFrom, currencyTo);

        final PayzumClient.RequestOptions options = new PayzumClient.RequestOptions();
        options.method = "GET";
        options.path = "/v1/estimate";
        options.authenticated = false;
        options.query = new LinkedHashMap<>();
        options.query.put("amount", amount);
        options.query.put("currency_from", currencyFrom);
        options.query.put("currency_to", currencyTo);

        return client.send(options);
    }

    /**
     * Read the minimum amount for a currency pair.
     *
     * <p>The endpoint ignores the network — {@code eth} reports the mainnet minimum
     * even when the cheapest chain is 20x lower — so treat it as a floor.
     *
     * @param currencyFrom the source currency
     * @param currencyTo   the target asset
     * @return the minimum, in both the asset and USD
     */
    public Map<String, Object> minAmount(final String currencyFrom, final String currencyTo) {
        requireCurrencies(currencyFrom, currencyTo);

        final PayzumClient.RequestOptions options = new PayzumClient.RequestOptions();
        options.method = "GET";
        options.path = "/v1/min-amount";
        options.authenticated = false;
        options.query = new LinkedHashMap<>();
        options.query.put("currency_from", currencyFrom);
        options.query.put("currency_to", currencyTo);

        return client.send(options);
    }

    private static void requireCurrencies(final String currencyFrom, final String currencyTo) {
        if (currencyFrom == null || currencyFrom.isEmpty() || currencyTo == null || currencyTo.isEmpty()) {
            throw new PayzumValidationException("currency", "from and to are required");
        }
    }
}
