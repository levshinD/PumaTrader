// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/factories/order.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.factories;

import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.orders.Order;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The optional terms every order from an {@link OrderFactory} can take. A builder can be built
 * more than once: each order gets a new client order ID, unless one was given.
 *
 * @param <B> the builder's own type
 * @param <T> the order type
 */
public abstract sealed class FactoryOrderBuilder<
                B extends FactoryOrderBuilder<B, T>, T extends Order>
        permits MarketOrderBuilder, RestingOrderBuilder {

    private final OrderFactory factory;
    final OrderDraft draft;
    private @Nullable ClientOrderId clientOrderId;

    FactoryOrderBuilder(OrderFactory factory, OrderDraft draft) {
        this.factory = factory;
        this.draft = draft;
    }

    abstract B self();

    abstract OrderType type();

    abstract T fromInit(OrderInitialized init);

    /** Good till cancelled by default. */
    public B timeInForce(TimeInForce value) {
        draft.timeInForce = Objects.requireNonNull(value, "timeInForce");
        return self();
    }

    /** Whether the order may only reduce a position. */
    public B reduceOnly(boolean value) {
        draft.reduceOnly = value;
        return self();
    }

    /** Whether the quantity is in the quote currency. */
    public B quoteQuantity(boolean value) {
        draft.quoteQuantity = value;
        return self();
    }

    /** The execution algorithm to work the order; the order becomes its primary order. */
    public B execAlgorithmId(@Nullable ExecAlgorithmId value) {
        draft.execAlgorithmId = value;
        return self();
    }

    /** The execution algorithm's parameters. */
    public B execAlgorithmParams(@Nullable Map<String, String> value) {
        draft.execAlgorithmParams = value;
        return self();
    }

    /** Custom tags. */
    public B tags(@Nullable List<String> value) {
        draft.tags = value;
        return self();
    }

    /** The client order ID to use, or {@code null} for the factory's next. */
    public B clientOrderId(@Nullable ClientOrderId value) {
        clientOrderId = value;
        return self();
    }

    /**
     * Builds the order. The client order ID is drawn before the order is checked, so a refused
     * order uses one up, as upstream.
     *
     * @throws IllegalArgumentException if the terms fail the order type's checks
     */
    public T build() {
        ClientOrderId id = clientOrderId == null ? factory.generateClientOrderId() : clientOrderId;
        return fromInit(factory.init(draft, type(), id));
    }
}
