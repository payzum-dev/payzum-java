package com.payzum;

import java.util.Collections;
import java.util.Map;

/**
 * One (asset, chain) pair from the catalogue.
 *
 * <p>Always the detailed form. The flat {@code currencies} array loses the chain,
 * so {@code eth} appears four times — Arbitrum, Base, Ethereum, Optimism — with no
 * way to tell them apart.
 */
public final class Currency {

    private final Map<String, Object> raw;

    Currency(final Map<String, Object> raw) {
        this.raw = Collections.unmodifiableMap(raw);
    }

    /**
     * The NP code, for example {@code usdcmatic}.
     *
     * @return the code
     */
    public String code() {
        return PayzumClient.stringField(raw, "code");
    }

    /**
     * The bare symbol, for example {@code usdc}.
     *
     * @return the symbol
     */
    public String symbol() {
        return PayzumClient.stringField(raw, "symbol");
    }

    /**
     * The chain.
     *
     * @return the network
     */
    public String network() {
        return PayzumClient.stringField(raw, "chain");
    }

    /**
     * The token standard, when there is one.
     *
     * @return the standard
     */
    public String standard() {
        return PayzumClient.stringField(raw, "standard");
    }

    /**
     * The minimum in USD.
     *
     * @return the minimum
     */
    public String minAmountUsd() {
        return PayzumClient.stringField(raw, "min_amount_usd");
    }

    /**
     * The asset's decimals.
     *
     * @return the decimals
     */
    public String decimals() {
        return PayzumClient.stringField(raw, "decimals");
    }

    /**
     * The contract address, null for a native asset.
     *
     * @return the address
     */
    public String contractAddress() {
        return PayzumClient.stringField(raw, "contract_address");
    }
}
