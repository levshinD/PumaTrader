// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/order/stubs.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.events.order;

import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TrailingOffsetType;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Order event fixtures, as upstream's {@code events/order/stubs.rs}, with upstream's test
 * defaults ({@code TestDefault}) and spec builders for the two events with many optional fields.
 */
public final class OrderEventStubs {

    private OrderEventStubs() {}

    public static final TraderId TRADER_ID = new TraderId("TRADER-001");
    public static final StrategyId STRATEGY_ID = new StrategyId("S-001");
    public static final StrategyId STRATEGY_ID_EMA_CROSS = new StrategyId("EMACross-001");
    public static final InstrumentId INSTRUMENT_ID = InstrumentId.parse("AUD/USD.SIM");
    public static final InstrumentId INSTRUMENT_ID_BTC_USDT = InstrumentId.parse("BTCUSDT.COINBASE");
    public static final ClientOrderId CLIENT_ORDER_ID = new ClientOrderId("O-19700101-000000-001-001-1");
    public static final VenueOrderId VENUE_ORDER_ID = new VenueOrderId("001");
    public static final AccountId ACCOUNT_ID = new AccountId("SIM-001");
    public static final TradeId TRADE_ID = new TradeId("1");
    public static final UUID4 UUID = UUID4.parse("16578139-a945-4b65-b46c-bc131a15d8e7");

    // Upstream's fixtures, each named as its upstream function.

    public static OrderFilled orderFilled() {
        return filled()
                .strategyId(STRATEGY_ID_EMA_CROSS)
                .instrumentId(INSTRUMENT_ID_BTC_USDT)
                .venueOrderId(new VenueOrderId("123456"))
                .orderType(OrderType.LIMIT)
                .lastQty(Quantity.parse("0.561"))
                .lastPx(Price.parse("22000"))
                .currency(Currency.USDT)
                .commission(Money.parse("12.2 USDT"))
                .build();
    }

    public static OrderDenied orderDeniedMaxSubmittedRate() {
        return new OrderDenied(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, "RATE_LIMIT_EXCEEDED", UUID, 0, 0, null);
    }

    public static OrderRejected orderRejectedInsufficientMargin() {
        return new OrderRejected(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, ACCOUNT_ID, "INSUFFICIENT_MARGIN", UUID, 0, 0, false, false,
                null);
    }

    public static OrderInitialized orderInitializedBuyLimit() {
        return initialized()
                .strategyId(STRATEGY_ID_EMA_CROSS)
                .instrumentId(INSTRUMENT_ID_BTC_USDT)
                .orderType(OrderType.LIMIT)
                .quantity(Quantity.parse("0.561"))
                .postOnly(true)
                .reduceOnly(true)
                .price(Price.parse("22000"))
                .emulationTrigger(TriggerType.BID_ASK)
                .triggerInstrumentId(INSTRUMENT_ID_BTC_USDT)
                .contingencyType(ContingencyType.OTO)
                .orderListId(new OrderListId("1"))
                .linkedOrderIds(List.of(new ClientOrderId("O-2020872378424")))
                .build();
    }

    public static OrderSubmitted orderSubmitted() {
        return new OrderSubmitted(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, ACCOUNT_ID, UUID, 0, 0, null);
    }

    public static OrderTriggered orderTriggered() {
        return new OrderTriggered(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, UUID, 0, 0, false, VENUE_ORDER_ID, ACCOUNT_ID, null);
    }

    public static OrderEmulated orderEmulated() {
        return new OrderEmulated(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, UUID, 0, 0, null);
    }

    public static OrderReleased orderReleased() {
        return new OrderReleased(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, Price.parse("22000"), UUID, 0, 0, null);
    }

    public static OrderUpdated orderUpdated() {
        return new OrderUpdated(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, VENUE_ORDER_ID, ACCOUNT_ID, Quantity.of(100),
                Price.parse("22000"), null, null, false, UUID, 0, 0, false, null);
    }

    public static OrderPendingUpdate orderPendingUpdate() {
        return new OrderPendingUpdate(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, ACCOUNT_ID, UUID, 0, 0, false, VENUE_ORDER_ID, null, null);
    }

    public static OrderPendingCancel orderPendingCancel() {
        return new OrderPendingCancel(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, ACCOUNT_ID, UUID, 0, 0, false, VENUE_ORDER_ID, null);
    }

    public static OrderModifyRejected orderModifyRejected() {
        return new OrderModifyRejected(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, "ORDER_DOES_NOT_EXIST", UUID, 0, 0, false, VENUE_ORDER_ID,
                ACCOUNT_ID, null);
    }

    public static OrderAccepted orderAccepted() {
        return new OrderAccepted(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, VENUE_ORDER_ID, ACCOUNT_ID, UUID, 0, 0, false, null);
    }

    public static OrderCancelRejected orderCancelRejected() {
        return new OrderCancelRejected(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, "ORDER_DOES_NOT_EXIST", UUID, 0, 0, false, VENUE_ORDER_ID,
                ACCOUNT_ID, null);
    }

    public static OrderExpired orderExpired() {
        return new OrderExpired(TRADER_ID, STRATEGY_ID_EMA_CROSS, INSTRUMENT_ID_BTC_USDT,
                CLIENT_ORDER_ID, UUID, 0, 0, false, VENUE_ORDER_ID, ACCOUNT_ID, null);
    }

    /** Upstream's {@code OrderInitializedSpec} with its defaults. */
    public static InitializedSpec initialized() {
        return new InitializedSpec();
    }

    /** Upstream's {@code OrderFilledSpec} with its defaults. */
    public static FilledSpec filled() {
        return new FilledSpec();
    }

    /** A builder for {@link OrderInitialized} with upstream's spec defaults. */
    public static final class InitializedSpec {
        private TraderId traderId = TRADER_ID;
        private StrategyId strategyId = STRATEGY_ID;
        private InstrumentId instrumentId = INSTRUMENT_ID;
        private ClientOrderId clientOrderId = CLIENT_ORDER_ID;
        private OrderSide orderSide = OrderSide.BUY;
        private OrderType orderType = OrderType.MARKET;
        private Quantity quantity = Quantity.of(100_000);
        private TimeInForce timeInForce = TimeInForce.DAY;
        private boolean postOnly;
        private boolean reduceOnly;
        private boolean quoteQuantity;
        private boolean reconciliation;
        private UUID4 eventId = UUID;
        private long tsEvent;
        private long tsInit;
        private @Nullable Price price;
        private @Nullable Price activationPrice;
        private @Nullable Price triggerPrice;
        private @Nullable TriggerType triggerType;
        private @Nullable Decimal limitOffset;
        private @Nullable Decimal trailingOffset;
        private @Nullable TrailingOffsetType trailingOffsetType;
        private @Nullable Long expireTime;
        private @Nullable Quantity displayQty;
        private @Nullable TriggerType emulationTrigger;
        private @Nullable InstrumentId triggerInstrumentId;
        private @Nullable ContingencyType contingencyType;
        private @Nullable OrderListId orderListId;
        private @Nullable List<ClientOrderId> linkedOrderIds;
        private @Nullable ClientOrderId parentOrderId;
        private @Nullable ExecAlgorithmId execAlgorithmId;
        private @Nullable Map<String, String> execAlgorithmParams;
        private @Nullable ClientOrderId execSpawnId;
        private @Nullable List<String> tags;
        private @Nullable UUID4 causationId;

        public InitializedSpec traderId(TraderId v) {
            traderId = v;
            return this;
        }

        public InitializedSpec strategyId(StrategyId v) {
            strategyId = v;
            return this;
        }

        public InitializedSpec instrumentId(InstrumentId v) {
            instrumentId = v;
            return this;
        }

        public InitializedSpec clientOrderId(ClientOrderId v) {
            clientOrderId = v;
            return this;
        }

        public InitializedSpec orderSide(OrderSide v) {
            orderSide = v;
            return this;
        }

        public InitializedSpec orderType(OrderType v) {
            orderType = v;
            return this;
        }

        public InitializedSpec quantity(Quantity v) {
            quantity = v;
            return this;
        }

        public InitializedSpec timeInForce(TimeInForce v) {
            timeInForce = v;
            return this;
        }

        public InitializedSpec postOnly(boolean v) {
            postOnly = v;
            return this;
        }

        public InitializedSpec reduceOnly(boolean v) {
            reduceOnly = v;
            return this;
        }

        public InitializedSpec quoteQuantity(boolean v) {
            quoteQuantity = v;
            return this;
        }

        public InitializedSpec reconciliation(boolean v) {
            reconciliation = v;
            return this;
        }

        public InitializedSpec eventId(UUID4 v) {
            eventId = v;
            return this;
        }

        public InitializedSpec tsEvent(long v) {
            tsEvent = v;
            return this;
        }

        public InitializedSpec tsInit(long v) {
            tsInit = v;
            return this;
        }

        public InitializedSpec price(@Nullable Price v) {
            price = v;
            return this;
        }

        public InitializedSpec activationPrice(@Nullable Price v) {
            activationPrice = v;
            return this;
        }

        public InitializedSpec triggerPrice(@Nullable Price v) {
            triggerPrice = v;
            return this;
        }

        public InitializedSpec triggerType(@Nullable TriggerType v) {
            triggerType = v;
            return this;
        }

        public InitializedSpec limitOffset(@Nullable Decimal v) {
            limitOffset = v;
            return this;
        }

        public InitializedSpec trailingOffset(@Nullable Decimal v) {
            trailingOffset = v;
            return this;
        }

        public InitializedSpec trailingOffsetType(@Nullable TrailingOffsetType v) {
            trailingOffsetType = v;
            return this;
        }

        public InitializedSpec expireTime(@Nullable Long v) {
            expireTime = v;
            return this;
        }

        public InitializedSpec displayQty(@Nullable Quantity v) {
            displayQty = v;
            return this;
        }

        public InitializedSpec emulationTrigger(@Nullable TriggerType v) {
            emulationTrigger = v;
            return this;
        }

        public InitializedSpec triggerInstrumentId(@Nullable InstrumentId v) {
            triggerInstrumentId = v;
            return this;
        }

        public InitializedSpec contingencyType(@Nullable ContingencyType v) {
            contingencyType = v;
            return this;
        }

        public InitializedSpec orderListId(@Nullable OrderListId v) {
            orderListId = v;
            return this;
        }

        public InitializedSpec linkedOrderIds(@Nullable List<ClientOrderId> v) {
            linkedOrderIds = v;
            return this;
        }

        public InitializedSpec parentOrderId(@Nullable ClientOrderId v) {
            parentOrderId = v;
            return this;
        }

        public InitializedSpec execAlgorithmId(@Nullable ExecAlgorithmId v) {
            execAlgorithmId = v;
            return this;
        }

        public InitializedSpec execAlgorithmParams(@Nullable Map<String, String> v) {
            execAlgorithmParams = v;
            return this;
        }

        public InitializedSpec execSpawnId(@Nullable ClientOrderId v) {
            execSpawnId = v;
            return this;
        }

        public InitializedSpec tags(@Nullable List<String> v) {
            tags = v;
            return this;
        }

        public InitializedSpec causationId(@Nullable UUID4 v) {
            causationId = v;
            return this;
        }

        public OrderInitialized build() {
            return new OrderInitialized(traderId, strategyId, instrumentId, clientOrderId,
                    orderSide, orderType, quantity, timeInForce, postOnly, reduceOnly,
                    quoteQuantity, reconciliation, eventId, tsEvent, tsInit, price,
                    activationPrice, triggerPrice, triggerType, limitOffset, trailingOffset,
                    trailingOffsetType, expireTime, displayQty, emulationTrigger,
                    triggerInstrumentId, contingencyType, orderListId, linkedOrderIds,
                    parentOrderId, execAlgorithmId, execAlgorithmParams, execSpawnId, tags,
                    causationId);
        }
    }

    /** A builder for {@link OrderFilled} with upstream's spec defaults. */
    public static final class FilledSpec {
        private TraderId traderId = TRADER_ID;
        private StrategyId strategyId = STRATEGY_ID;
        private InstrumentId instrumentId = INSTRUMENT_ID;
        private ClientOrderId clientOrderId = CLIENT_ORDER_ID;
        private VenueOrderId venueOrderId = VENUE_ORDER_ID;
        private AccountId accountId = ACCOUNT_ID;
        private TradeId tradeId = TRADE_ID;
        private OrderSide orderSide = OrderSide.BUY;
        private OrderType orderType = OrderType.MARKET;
        private Quantity lastQty = Quantity.of(100_000);
        private Price lastPx = Price.parse("1.00000");
        private Currency currency = Currency.USD;
        private LiquiditySide liquiditySide = LiquiditySide.TAKER;
        private UUID4 eventId = UUID;
        private long tsEvent;
        private long tsInit;
        private boolean reconciliation;
        private @Nullable PositionId positionId;
        private @Nullable Money commission;
        private @Nullable Map<String, String> info;
        private @Nullable UUID4 causationId;

        public FilledSpec strategyId(StrategyId v) {
            strategyId = v;
            return this;
        }

        public FilledSpec instrumentId(InstrumentId v) {
            instrumentId = v;
            return this;
        }

        public FilledSpec clientOrderId(ClientOrderId v) {
            clientOrderId = v;
            return this;
        }

        public FilledSpec venueOrderId(VenueOrderId v) {
            venueOrderId = v;
            return this;
        }

        public FilledSpec tradeId(TradeId v) {
            tradeId = v;
            return this;
        }

        public FilledSpec orderSide(OrderSide v) {
            orderSide = v;
            return this;
        }

        public FilledSpec orderType(OrderType v) {
            orderType = v;
            return this;
        }

        public FilledSpec lastQty(Quantity v) {
            lastQty = v;
            return this;
        }

        public FilledSpec lastPx(Price v) {
            lastPx = v;
            return this;
        }

        public FilledSpec currency(Currency v) {
            currency = v;
            return this;
        }

        public FilledSpec liquiditySide(LiquiditySide v) {
            liquiditySide = v;
            return this;
        }

        public FilledSpec eventId(UUID4 v) {
            eventId = v;
            return this;
        }

        public FilledSpec tsEvent(long v) {
            tsEvent = v;
            return this;
        }

        public FilledSpec positionId(@Nullable PositionId v) {
            positionId = v;
            return this;
        }

        public FilledSpec commission(@Nullable Money v) {
            commission = v;
            return this;
        }

        public FilledSpec info(@Nullable Map<String, String> v) {
            info = v;
            return this;
        }

        public FilledSpec causationId(@Nullable UUID4 v) {
            causationId = v;
            return this;
        }

        public OrderFilled build() {
            return new OrderFilled(traderId, strategyId, instrumentId, clientOrderId,
                    venueOrderId, accountId, tradeId, orderSide, orderType, lastQty, lastPx,
                    currency, liquiditySide, eventId, tsEvent, tsInit, reconciliation,
                    positionId, commission, info, causationId);
        }
    }
}
