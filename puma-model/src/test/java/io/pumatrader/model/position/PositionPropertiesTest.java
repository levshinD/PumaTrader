// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.position;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.jspecify.annotations.Nullable;

/** The position properties of {@code docs/specs/positions.md}, on Deribit instruments. */
class PositionPropertiesTest {

    private static final Instrument LINEAR =
            Objects.requireNonNull(PositionSequenceOracleTest.INSTRUMENTS.get("BTC_USDC-PERPETUAL"));
    private static final Instrument INVERSE =
            Objects.requireNonNull(PositionSequenceOracleTest.INSTRUMENTS.get("BTC-PERPETUAL"));

    record Fill(OrderSide side, long units, long halfTicks) { }

    /** A price in 0.5 USD ticks, from 1,000.0 to 200,000.0. */
    @Provide
    Arbitrary<Long> halfTicks() {
        return Arbitraries.longs().between(2_000, 400_000);
    }

    /** A quantity in size increments: 0.0001 BTC linear, 10 USD inverse. */
    @Provide
    Arbitrary<Long> units() {
        return Arbitraries.longs().between(1, 50_000);
    }

    @Provide
    Arbitrary<List<Fill>> fills() {
        Arbitrary<Fill> fill = Combinators.combine(Arbitraries.of(OrderSide.class),
                Arbitraries.longs().between(1, 5_000), halfTicks()).as(Fill::new);
        return fill.list().ofMinSize(1).ofMaxSize(12);
    }

    @Property
    void sameEntryAndExitPriceWithoutCommissionRealizesNothing(@ForAll OrderSide side,
            @ForAll("units") long units, @ForAll("halfTicks") long halfTicks,
            @ForAll boolean inverse, @ForAll("units") long firstClose) {
        Instrument instrument = inverse ? INVERSE : LINEAR;
        Quantity qty = quantity(instrument, units);
        Price px = price(halfTicks);
        MutablePosition position =
                new MutablePosition(instrument, fill(instrument, 1, side, qty, px));
        long partial = Math.min(firstClose, units - 1);
        if (partial > 0) {
            position.apply(fill(instrument, 2, opposite(side), quantity(instrument, partial), px));
            position.apply(fill(instrument, 3, opposite(side),
                    quantity(instrument, units - partial), px));
        } else {
            position.apply(fill(instrument, 2, opposite(side), qty, px));
        }

        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(Objects.requireNonNull(position.realizedPnl()).isZero()).isTrue();
    }

    @Property
    void linearRoundTripRealizesThePriceDifference(@ForAll OrderSide side,
            @ForAll("units") long units, @ForAll("halfTicks") long entryTicks,
            @ForAll("halfTicks") long exitTicks) {
        Quantity qty = quantity(LINEAR, units);
        MutablePosition position = new MutablePosition(LINEAR,
                fill(LINEAR, 1, side, qty, price(entryTicks)));
        position.apply(fill(LINEAR, 2, opposite(side), qty, price(exitTicks)));

        BigDecimal difference = BigDecimal.valueOf((exitTicks - entryTicks) * 5, 1);
        BigDecimal expected = difference.multiply(new BigDecimal(qty.toString()))
                .multiply(new BigDecimal(LINEAR.multiplier().toString()))
                .multiply(BigDecimal.valueOf(side == OrderSide.BUY ? 1 : -1))
                .setScale(LINEAR.settlementCurrency().precision(), RoundingMode.HALF_EVEN);

        Money realized = Objects.requireNonNull(position.realizedPnl());
        assertThat(new BigDecimal(realized.asDecimal().toString())).isEqualByComparingTo(expected);
        assertThat(realized.currency()).isEqualTo(LINEAR.settlementCurrency());
    }

    @Property
    void quantityAndSideAgreeWithSignedQuantity(@ForAll("fills") List<Fill> fills,
            @ForAll boolean inverse) {
        Instrument instrument = inverse ? INVERSE : LINEAR;
        @Nullable MutablePosition position = null;
        int step = 0;
        for (Fill f : fills) {
            step++;
            OrderFilled fill = fill(instrument, step, f.side(), quantity(instrument, f.units()),
                    price(f.halfTicks()));
            if (position == null) {
                position = new MutablePosition(instrument, fill);
            } else {
                position.apply(fill);
            }
            Decimal signed = position.signedQty();

            assertThat(position.quantity().asDecimal()).isEqualTo(signed.abs());
            PositionSide expectedSide = switch (signed.signum()) {
                case 1 -> PositionSide.LONG;
                case -1 -> PositionSide.SHORT;
                default -> PositionSide.FLAT;
            };
            assertThat(position.side()).isEqualTo(expectedSide);
            assertThat(position.isClosed()).isEqualTo(expectedSide == PositionSide.FLAT);
            assertThat(position.peakQty().compareTo(position.quantity())).isNotNegative();
            assertThat(position.buyQty().asDecimal().subtract(position.sellQty().asDecimal()))
                    .isEqualTo(signed);
        }
    }

    private static OrderSide opposite(OrderSide side) {
        return side == OrderSide.BUY ? OrderSide.SELL : OrderSide.BUY;
    }

    private static Quantity quantity(Instrument instrument, long units) {
        return Quantity.fromRaw(Math.multiplyExact(units, instrument.sizeIncrement().raw()),
                instrument.sizePrecision());
    }

    private static Price price(long halfTicks) {
        return Price.parse(BigDecimal.valueOf(halfTicks * 5, 1).toPlainString());
    }

    private static OrderFilled fill(Instrument instrument, int step, OrderSide side, Quantity qty,
            Price px) {
        return PositionTestKit.spec(instrument).clientOrderId("O-" + step).tradeId("T-" + step)
                .side(side).lastQty(qty).lastPx(px).currency(instrument.quoteCurrency())
                .positionId("P-1").commission((Money) null).build();
    }
}
