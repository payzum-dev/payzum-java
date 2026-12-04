package com.payzum;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The platform-wide catalogue.
 *
 * <p>It is not a merchant's allowlist: no endpoint exposes that outside a draft,
 * so an integration must not build its own coin picker from this list.
 */
public final class CurrenciesResource {

    private final PayzumClient client;

    private List<Currency> cached;

    CurrenciesResource(final PayzumClient client) {
        this.client = client;
    }

    /**
     * The catalogue, cached for the life of the client.
     *
     * @return every (asset, chain) pair
     */
    public synchronized List<Currency> list() {
        if (cached != null) {
            return cached;
        }

        final PayzumClient.RequestOptions options = new PayzumClient.RequestOptions();
        options.method = "GET";
        options.path = "/v1/currencies";
        options.authenticated = false;

        final Map<String, Object> document = client.send(options);
        final List<Currency> collected = new ArrayList<>();
        final Object rows = PayzumClient.field(document, "currencies_detailed");

        if (rows instanceof List) {
            for (final Object row : (List<?>) rows) {
                if (row instanceof Map) {
                    @SuppressWarnings("unchecked")
                    final Map<String, Object> entry = (Map<String, Object>) row;
                    collected.add(new Currency(entry));
                }
            }
        }

        cached = Collections.unmodifiableList(collected);
        return cached;
    }

    /**
     * The entry for an exact code, when the catalogue has it.
     *
     * @param code the NP code
     * @return the entry, or null
     */
    public Currency find(final String code) {
        for (final Currency currency : list()) {
            if (currency.code() != null && currency.code().equals(code)) {
                return currency;
            }
        }

        return null;
    }

    /**
     * Every asset the catalogue lists on a chain.
     *
     * @param network the chain
     * @return the matching entries
     */
    public List<Currency> onChain(final String network) {
        final List<Currency> matches = new ArrayList<>();

        for (final Currency currency : list()) {
            if (currency.network() != null && currency.network().equals(network)) {
                matches.add(currency);
            }
        }

        return Collections.unmodifiableList(matches);
    }

    /** Drops the cache, so the next call fetches again. */
    public synchronized void invalidate() {
        cached = null;
    }
}
