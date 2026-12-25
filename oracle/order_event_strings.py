# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""
Writes NautilusTrader's string forms of every order event, for `OrderEventStringsTest`.

Each row is `case<TAB>str<TAB>repr`: `str` is upstream's `Display`, `repr` its `Debug`. The Java
test builds the same event for each case name, so a case changed here must change there too.

    oracle/.venv/bin/python -I oracle/order_event_strings.py \
        > puma-model/src/test/resources/oracle/order-event-strings.tsv
"""

import nautilus_trader.model as m
from nautilus_trader.core import UUID4

T = m.TraderId("TRADER-001")
S = m.StrategyId("EMACross-001")
I = m.InstrumentId.from_str("BTCUSDT.COINBASE")
C = m.ClientOrderId("O-19700101-000000-001-001-1")
V = m.VenueOrderId("V-001")
A = m.AccountId("SIM-001")
U = UUID4.from_str("16578139-a945-4b65-b46c-bc131a15d8e7")
TS_EVENT = 1_000
TS_INIT = 2_000
PX = m.Price.from_str("22000.50")
QTY = m.Quantity.from_str("1500.25")


def cases():
    yield "initialized.minimal", m.OrderInitialized(
        T, S, I, C, m.OrderSide.BUY, m.OrderType.MARKET, QTY, m.TimeInForce.DAY,
        False, False, False, False, U, TS_EVENT, TS_INIT,
    )
    yield "initialized.full", m.OrderInitialized(
        T, S, I, C, m.OrderSide.SELL, m.OrderType.STOP_LIMIT, QTY, m.TimeInForce.GTC,
        True, True, True, False, U, TS_EVENT, TS_INIT,
        price=PX,
        trigger_price=m.Price.from_str("21000.00"),
        trigger_type=m.TriggerType.LAST_PRICE,
        emulation_trigger=m.TriggerType.BID_ASK,
        trigger_instrument_id=m.InstrumentId.from_str("ETHUSDT.COINBASE"),
        contingency_type=m.ContingencyType.OTO,
        order_list_id=m.OrderListId("OL-1"),
        linked_order_ids=[m.ClientOrderId("O-2"), m.ClientOrderId("O-3")],
        parent_order_id=m.ClientOrderId("O-0"),
        exec_algorithm_id=m.ExecAlgorithmId("TWAP"),
        exec_algorithm_params={"horizon_secs": "20", "say \"hi\"": "a\\b"},
        exec_spawn_id=m.ClientOrderId("O-9"),
        tags=["tag-1", "tag-2"],
    )
    yield "initialized.empty-lists", m.OrderInitialized(
        T, S, I, C, m.OrderSide.BUY, m.OrderType.LIMIT, QTY, m.TimeInForce.GTC,
        False, False, False, False, U, TS_EVENT, TS_INIT,
        price=PX, linked_order_ids=[], exec_algorithm_params={}, tags=[],
    )
    yield "denied", m.OrderDenied(T, S, I, C, "RATE_LIMIT_EXCEEDED", U, TS_EVENT, TS_INIT)
    yield "emulated", m.OrderEmulated(T, S, I, C, U, TS_EVENT, TS_INIT)
    yield "released", m.OrderReleased(T, S, I, C, PX, U, TS_EVENT, TS_INIT)
    yield "submitted", m.OrderSubmitted(T, S, I, C, A, U, TS_EVENT, TS_INIT)
    yield "accepted", m.OrderAccepted(T, S, I, C, V, A, U, TS_EVENT, TS_INIT, False)
    yield "rejected", m.OrderRejected(
        T, S, I, C, A, "POST_ONLY_WOULD_EXECUTE", U, TS_EVENT, TS_INIT, False, True,
    )
    yield "canceled.minimal", m.OrderCanceled(T, S, I, C, U, TS_EVENT, TS_INIT, False)
    yield "canceled.full", m.OrderCanceled(
        T, S, I, C, U, TS_EVENT, TS_INIT, True, venue_order_id=V, account_id=A,
        reason="not-enough-liquidity",
    )
    yield "expired.minimal", m.OrderExpired(T, S, I, C, U, TS_EVENT, TS_INIT, False)
    yield "expired.full", m.OrderExpired(
        T, S, I, C, U, TS_EVENT, TS_INIT, False, venue_order_id=V, account_id=A,
    )
    yield "triggered.minimal", m.OrderTriggered(T, S, I, C, U, TS_EVENT, TS_INIT, False)
    yield "triggered.full", m.OrderTriggered(
        T, S, I, C, U, TS_EVENT, TS_INIT, False, venue_order_id=V, account_id=A,
    )
    yield "pending-update.minimal", m.OrderPendingUpdate(
        T, S, I, C, None, U, TS_EVENT, TS_INIT, False,
    )
    yield "pending-update.full", m.OrderPendingUpdate(
        T, S, I, C, A, U, TS_EVENT, TS_INIT, False, venue_order_id=V,
    )
    yield "pending-cancel.minimal", m.OrderPendingCancel(
        T, S, I, C, None, U, TS_EVENT, TS_INIT, False,
    )
    yield "pending-cancel.full", m.OrderPendingCancel(
        T, S, I, C, A, U, TS_EVENT, TS_INIT, False, venue_order_id=V,
    )
    yield "modify-denied", m.OrderModifyDenied(
        T, S, I, C, "COMMAND_NOT_SENT", U, TS_EVENT, TS_INIT, venue_order_id=V, account_id=A,
    )
    yield "modify-rejected.minimal", m.OrderModifyRejected(
        T, S, I, C, "ORDER_DOES_NOT_EXIST", U, TS_EVENT, TS_INIT, False,
    )
    yield "modify-rejected.full", m.OrderModifyRejected(
        T, S, I, C, "ORDER_DOES_NOT_EXIST", U, TS_EVENT, TS_INIT, False,
        venue_order_id=V, account_id=A,
    )
    yield "cancel-denied", m.OrderCancelDenied(
        T, S, I, C, "COMMAND_NOT_SENT", U, TS_EVENT, TS_INIT,
    )
    yield "cancel-rejected.minimal", m.OrderCancelRejected(
        T, S, I, C, "ORDER_DOES_NOT_EXIST", U, TS_EVENT, TS_INIT, False,
    )
    yield "cancel-rejected.full", m.OrderCancelRejected(
        T, S, I, C, "ORDER_DOES_NOT_EXIST", U, TS_EVENT, TS_INIT, False,
        venue_order_id=V, account_id=A,
    )
    yield "updated.minimal", m.OrderUpdated(T, S, I, C, QTY, U, TS_EVENT, TS_INIT, False)
    yield "updated.full", m.OrderUpdated(
        T, S, I, C, QTY, U, TS_EVENT, TS_INIT, False, venue_order_id=V, account_id=A,
        price=PX, trigger_price=m.Price.from_str("21000.00"),
        protection_price=m.Price.from_str("20500.00"), is_quote_quantity=True,
    )
    yield "filled.minimal", m.OrderFilled(
        T, S, I, C, V, A, m.TradeId("T-1"), m.OrderSide.BUY, m.OrderType.LIMIT, QTY, PX,
        m.Currency.from_str("USDT"), m.LiquiditySide.MAKER, U, TS_EVENT, TS_INIT, False,
    )
    yield "filled.full", m.OrderFilled(
        T, S, I, C, V, A, m.TradeId("T-1"), m.OrderSide.SELL, m.OrderType.MARKET, QTY, PX,
        m.Currency.from_str("USDT"), m.LiquiditySide.TAKER, U, TS_EVENT, TS_INIT, True,
        position_id=m.PositionId("P-1"), commission=m.Money.from_str("12.2 USDT"),
        info={"liquidation": "true"},
    )
    yield "fill-voided.minimal", m.OrderFillVoided(
        T, S, I, C, V, A, "CORRECTION-001", m.TradeId("T-1"), QTY, m.OrderSide.BUY,
        m.OrderType.MARKET, PX, m.Currency.from_str("USDT"), m.LiquiditySide.TAKER,
        U, TS_EVENT, TS_INIT, False,
    )
    yield "fill-voided.full", m.OrderFillVoided(
        T, S, I, C, V, A, "CORRECTION-001", m.TradeId("T-1"), QTY, m.OrderSide.BUY,
        m.OrderType.MARKET, PX, m.Currency.from_str("USDT"), m.LiquiditySide.TAKER,
        U, TS_EVENT, TS_INIT, True, is_reopened=True,
        commission_voided=m.Money.from_str("2.50 USDT"), position_id=m.PositionId("P-1"),
        reason="exchange bust", info={"source": "venue"},
    )


def main():
    for name, event in cases():
        text, debug = str(event), repr(event)
        assert "\t" not in text + debug and "\n" not in text + debug, name
        print(f"{name}\t{text}\t{debug}")


if __name__ == "__main__":
    main()
