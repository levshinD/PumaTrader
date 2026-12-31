// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/stubs.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.position;

import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.instruments.CryptoOption;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.instruments.InstrumentStubs;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;

/**
 * Upstream's position test fixtures.
 *
 * <p>Upstream runs most position tests on spot currency pairs ({@code audusd_sim}, {@code
 * currency_pair_btcusdt}, {@code currency_pair_ethusdt}), which are not ported. Their stand-ins
 * here are linear perpetuals with the same ID, currencies, precisions and limits. The position
 * code uses the pair type only for base-currency commission adjustments, which are not ported
 * either.
 */
public final class PositionTestKit {

    public static final TraderId TRADER_ID = new TraderId("TRADER-001");
    public static final StrategyId STRATEGY_ID = new StrategyId("S-001");
    public static final ClientOrderId CLIENT_ORDER_ID = new ClientOrderId("O-19700101-000000-001-001-1");
    public static final VenueOrderId VENUE_ORDER_ID = new VenueOrderId("001");
    public static final AccountId ACCOUNT_ID = new AccountId("SIM-001");

    /** Distinct event IDs, as upstream's seeded {@code test_uuid}. */
    private static final AtomicLong NEXT_UUID = new AtomicLong(1);

    private PositionTestKit() {}

    public static UUID4 nextUuid() {
        long n = NEXT_UUID.getAndIncrement();
        return UUID4.parse(String.format("00000000-0000-4000-8000-%012x", n));
    }

    public static Decimal dec(String value) {
        return Decimal.parse(value);
    }

    public static Quantity qty(String value) {
        return Quantity.parse(value);
    }

    public static Quantity qty(long value) {
        return Quantity.of(value);
    }

    public static Price px(String value) {
        return Price.parse(value);
    }

    public static Money money(String value) {
        return Money.parse(value);
    }

    /** Upstream's {@code native_money}: rounded half to even to nine decimals, then exact. */
    public static Money nativeMoney(Decimal value, Currency currency) {
        return Money.fromDecimalExact(value.roundDp(9, Decimal.RoundingStrategy.MIDPOINT_NEAREST_EVEN),
                currency);
    }

    // ---------------------------------------------------------------------------------------------
    // Instruments
    // ---------------------------------------------------------------------------------------------

    /** {@code audusd_sim}'s terms on a linear perpetual. */
    public static CryptoPerpetual audusdSim() {
        return CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("AUD/USD.SIM"))
                .rawSymbol(new Symbol("AUD/USD"))
                .baseCurrency(Currency.fromCode("AUD"))
                .quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.USD)
                .isInverse(false)
                .pricePrecision(5)
                .sizePrecision(0)
                .priceIncrement(px("0.00001"))
                .sizeIncrement(qty("1"))
                .lotSize(qty("1000"))
                .maxQuantity(qty("1000000"))
                .minQuantity(qty("100"))
                .marginInit(dec("0.03"))
                .marginMaint(dec("0.03"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    /** {@code currency_pair_btcusdt}'s terms on a linear perpetual. */
    public static CryptoPerpetual btcusdt() {
        return InstrumentStubs.linearBtcusdt();
    }

    /** {@code currency_pair_ethusdt}'s terms on a linear perpetual. */
    public static CryptoPerpetual ethusdt() {
        return InstrumentStubs.linearEthusdt();
    }

    public static CryptoPerpetual cryptoPerpetualEthusdt() {
        return InstrumentStubs.cryptoPerpetualEthusdt();
    }

    /** {@code btcusd_bybit}: an inverse BTC perpetual. */
    public static CryptoPerpetual btcusdBybit() {
        return InstrumentStubs.btcusdBybit();
    }

    /** {@code ethusd_bybit}: an inverse ETH perpetual. */
    public static CryptoPerpetual ethusdBybit() {
        return CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("ETHUSD.BYBIT"))
                .rawSymbol(new Symbol("ETHUSD"))
                .baseCurrency(Currency.ETH)
                .quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.ETH)
                .isInverse(true)
                .pricePrecision(2)
                .sizePrecision(0)
                .priceIncrement(px("0.05"))
                .sizeIncrement(qty("1"))
                .maxPrice(px("10000000"))
                .minPrice(px("0.01"))
                .marginInit(dec("0.01"))
                .marginMaint(dec("0.0035"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    /** {@code crypto_option_btc_deribit} with upstream's test edits: inverse, multiplier 0.01. */
    public static CryptoOption inverseCryptoOptionBtcDeribit() {
        return InstrumentStubs.cryptoOptionBtcDeribit().toBuilder()
                .isInverse(true)
                .multiplier(qty("0.01"))
                .build();
    }

    /**
     * Upstream's {@code calculate_commission}: the notional at {@code lastPx} times the rate, in
     * {@code double}s as upstream, in the base currency for inverse instruments.
     */
    public static Money calculateCommission(Instrument instrument, Quantity lastQty, Price lastPx,
            String feeRate) {
        double notional = instrument.calculateNotionalValue(lastQty, lastPx, false).asDouble();
        double commission = notional * Double.parseDouble(feeRate);
        Currency currency = instrument.isInverse()
                ? instrument.baseCurrency().orElseThrow() : instrument.quoteCurrency();
        return Money.of(commission, currency);
    }

    // ---------------------------------------------------------------------------------------------
    // Positions
    // ---------------------------------------------------------------------------------------------

    /** {@code stub_position_long}: one AUD/USD bought at 1.0002. */
    public static MutablePosition stubPositionLong() {
        return new MutablePosition(audusdSim(),
                stub(audusdSim(), OrderSide.BUY, qty(1)).lastPx("1.0002").build());
    }

    /** {@code stub_position_short}: one AUD/USD sold at 22000.0. */
    public static Position stubPositionShort() {
        return new MutablePosition(audusdSim(),
                stub(audusdSim(), OrderSide.SELL, qty(1)).lastPx("22000.0").build());
    }

    /** Every value a position exposes, for checking that a refused fill changed nothing. */
    public static List<Object> state(Position p) {
        List<Object> values = new ArrayList<>();
        values.add(p.events());
        values.add(p.tradeIds());
        values.add(p.openingOrderId());
        values.add(Objects.toString(p.closingOrderId()));
        values.add(p.entry());
        values.add(p.side());
        values.add(p.signedQty().toString());
        values.add(p.quantity());
        values.add(p.peakQty());
        values.add(p.tsInit());
        values.add(p.tsOpened());
        values.add(p.tsLast());
        values.add(Objects.toString(p.tsClosed()));
        values.add(p.durationNs());
        values.add(p.avgPxOpen().toString());
        values.add(Objects.toString(p.avgPxClose()));
        values.add(p.realizedReturn());
        values.add(Objects.toString(p.realizedPnl()));
        values.add(p.buyQty());
        values.add(p.sellQty());
        values.add(p.commissions());
        values.add(p.costOpen().toString());
        values.add(p.costClose().toString());
        values.add(p.qtyClosed().toString());
        values.add(p.realizedPnlRemainder().toString());
        values.add(p.inverseGrossPnlClosed().toString());
        values.add(p.inverseEntryNotionalClosed().toString());
        return values;
    }

    // ---------------------------------------------------------------------------------------------
    // Fills
    // ---------------------------------------------------------------------------------------------

    /**
     * Upstream's {@code OrderFilledSpec} defaults: AUD/USD.SIM, BUY 100,000 at 1.00000 in USD,
     * TAKER, trade ID 1, no position ID and no commission.
     */
    public static FillBuilder spec() {
        return new FillBuilder();
    }

    /** {@code OrderFilledSpec} on {@code instrument}. */
    public static FillBuilder spec(Instrument instrument) {
        return new FillBuilder().instrumentId(instrument.id());
    }

    /**
     * Upstream's {@code TestOrderEventStubs::filled} for a market order of {@code orderQty} on
     * {@code instrument}: at 1.0, MAKER, position ID 1, a 2 USD commission, and a trade ID made
     * from the client order ID.
     */
    public static FillBuilder stub(Instrument instrument, OrderSide side, Quantity orderQty) {
        return new FillBuilder()
                .instrumentId(instrument.id())
                .side(side)
                .lastQty(orderQty)
                .lastPx("1.0")
                .currency(instrument.quoteCurrency())
                .liquiditySide(LiquiditySide.MAKER)
                .positionId("1")
                .commission("2 USD")
                .stubTradeId();
    }

    /** Upstream's {@code inverse_fill}: a spec fill with a zero BTC commission. */
    public static OrderFilled inverseFill(Instrument instrument, String positionId, String tradeId,
            OrderSide side, String quantity, String price) {
        return spec(instrument).positionId(positionId).tradeId(tradeId).side(side)
                .lastQty(quantity).lastPx(price).commission(Money.zero(Currency.BTC)).build();
    }

    public static final class FillBuilder {
        TraderId traderId = TRADER_ID;
        StrategyId strategyId = STRATEGY_ID;
        InstrumentId instrumentId = InstrumentId.parse("AUD/USD.SIM");
        ClientOrderId clientOrderId = CLIENT_ORDER_ID;
        VenueOrderId venueOrderId = VENUE_ORDER_ID;
        AccountId accountId = ACCOUNT_ID;
        @Nullable TradeId tradeId = new TradeId("1");
        boolean stubTradeId;
        OrderSide side = OrderSide.BUY;
        Quantity lastQty = Quantity.of(100_000);
        Price lastPx = px("1.00000");
        Currency currency = Currency.USD;
        LiquiditySide liquiditySide = LiquiditySide.TAKER;
        @Nullable UUID4 eventId;
        long tsEvent;
        long tsInit;
        @Nullable PositionId positionId;
        @Nullable Money commission;
        @Nullable UUID4 causationId;

        public FillBuilder instrumentId(InstrumentId value) {
            instrumentId = value;
            return this;
        }

        public FillBuilder instrumentId(String value) {
            return instrumentId(InstrumentId.parse(value));
        }

        public FillBuilder clientOrderId(String value) {
            clientOrderId = new ClientOrderId(value);
            return this;
        }

        public FillBuilder venueOrderId(String value) {
            venueOrderId = new VenueOrderId(value);
            return this;
        }

        public FillBuilder strategyId(String value) {
            strategyId = new StrategyId(value);
            return this;
        }

        public FillBuilder accountId(String value) {
            accountId = new AccountId(value);
            return this;
        }

        public FillBuilder tradeId(String value) {
            tradeId = new TradeId(value);
            stubTradeId = false;
            return this;
        }

        /** The stub's trade ID: the client order ID with each O replaced by E. */
        public FillBuilder stubTradeId() {
            stubTradeId = true;
            return this;
        }

        public FillBuilder side(OrderSide value) {
            side = value;
            return this;
        }

        public FillBuilder lastQty(Quantity value) {
            lastQty = value;
            return this;
        }

        public FillBuilder lastQty(String value) {
            return lastQty(qty(value));
        }

        public FillBuilder lastQty(long value) {
            return lastQty(qty(value));
        }

        public FillBuilder lastPx(Price value) {
            lastPx = value;
            return this;
        }

        public FillBuilder lastPx(String value) {
            return lastPx(px(value));
        }

        public FillBuilder currency(Currency value) {
            currency = value;
            return this;
        }

        public FillBuilder liquiditySide(LiquiditySide value) {
            liquiditySide = value;
            return this;
        }

        public FillBuilder eventId(UUID4 value) {
            eventId = value;
            return this;
        }

        public FillBuilder ts(long value) {
            tsEvent = value;
            return this;
        }

        public FillBuilder tsInit(long value) {
            tsInit = value;
            return this;
        }

        public FillBuilder positionId(@Nullable String value) {
            positionId = value != null ? new PositionId(value) : null;
            return this;
        }

        public FillBuilder positionId(PositionId value) {
            positionId = value;
            return this;
        }

        public FillBuilder commission(@Nullable Money value) {
            commission = value;
            return this;
        }

        public FillBuilder commission(String value) {
            return commission(Money.parse(value));
        }

        public FillBuilder causationId(UUID4 value) {
            causationId = value;
            return this;
        }

        public OrderFilled build() {
            TradeId trade = stubTradeId
                    ? new TradeId(clientOrderId.value().replace('O', 'E'))
                    : Objects.requireNonNull(tradeId);
            return new OrderFilled(traderId, strategyId, instrumentId, clientOrderId, venueOrderId,
                    accountId, trade, side, OrderType.MARKET, lastQty, lastPx, currency,
                    liquiditySide, eventId != null ? eventId : nextUuid(), tsEvent, tsInit, false,
                    positionId, commission, null, causationId);
        }
    }

    /** A copy of {@code fill} with a new event ID and the given changes. */
    public static FillBuilder refill(OrderFilled fill) {
        FillBuilder b = new FillBuilder();
        b.traderId = fill.traderId();
        b.strategyId = fill.strategyId();
        b.instrumentId = fill.instrumentId();
        b.clientOrderId = fill.clientOrderId();
        b.venueOrderId = fill.venueOrderId();
        b.accountId = fill.accountId();
        b.tradeId = fill.tradeId();
        b.side = fill.orderSide();
        b.lastQty = fill.lastQty();
        b.lastPx = fill.lastPx();
        b.currency = fill.currency();
        b.liquiditySide = fill.liquiditySide();
        b.tsEvent = fill.tsEvent();
        b.tsInit = fill.tsInit();
        b.positionId = fill.positionId();
        b.commission = fill.commission();
        b.causationId = fill.causationId();
        return b;
    }
}
