# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""
Runs scripted event sequences through NautilusTrader's orders, for `OrderSequenceOracleTest`.

Each row is one step of one case:

    case  type  step  action  outcome  status  quantity  filled  leaves  avg_px  ts_closed  str

`outcome` is `ok` or the error message; the state columns are read after the step, and `str` is
the order's `Display`. Step 0 is the new order. The Java test parses the same actions, so the
action syntax here and there must match:

    submit | accept | reject | deny | emulate | release | cancel | expire | trigger
    pending_update | pending_cancel | modify_rejected | cancel_rejected
    update:QTY[:price=P][:trigger=P] | fill:QTY:PX:TRADE_ID
    void:QTY:PX:TRADE_ID[:reopened][:reconciliation]

A void names the price of the fill it corrects, as its identity must match that fill.

Event timestamps are ten times the step number. The oracle predates causation IDs and
pending-update quantities, so no case uses them.

    oracle/.venv/bin/python -I oracle/order_sequences.py \
        > puma-model/src/test/resources/oracle/order-sequences.tsv
"""

import nautilus_trader.model as m
from nautilus_trader.core import UUID4

T = m.TraderId("TRADER-001")
S = m.StrategyId("S-001")
I = m.InstrumentId.from_str("AUD/USD.SIM")
C = m.ClientOrderId("O-19700101-000000-001-001-1")
V = m.VenueOrderId("V-001")
A = m.AccountId("SIM-001")
U = UUID4.from_str("16578139-a945-4b65-b46c-bc131a15d8e7")
QTY = m.Quantity.from_str("100")
PX = m.Price.from_str("1.00000")
TRIGGER = m.Price.from_str("1.10000")

CASES = [
    ("limit-filled", "limit", ["submit", "accept", "fill:40:1.00000:T-1", "fill:60:0.99990:T-2"]),
    ("limit-partial-cancel-late-fill", "limit",
     ["submit", "accept", "fill:30:1.00000:T-1", "cancel", "fill:20:1.00000:T-2", "cancel",
      "cancel"]),
    ("limit-update-then-fill", "limit",
     ["submit", "accept", "pending_update", "update:80:price=1.00010", "fill:80:1.00010:T-1"]),
    ("limit-modify-rejected", "limit",
     ["submit", "accept", "pending_update", "modify_rejected", "pending_update",
      "fill:10:1.00000:T-1", "modify_rejected"]),
    ("limit-cancel-rejected", "limit",
     ["submit", "accept", "pending_cancel", "cancel_rejected", "pending_cancel", "cancel"]),
    ("limit-update-and-cancel-pending", "limit",
     ["submit", "accept", "pending_update", "pending_cancel", "modify_rejected",
      "cancel_rejected", "pending_cancel", "cancel"]),
    ("limit-invalid-transitions", "limit",
     ["submit", "submit", "accept", "deny", "trigger", "update:100:trigger=1.20000",
      "fill:100:1.00000:T-1", "cancel", "fill:1:1.00000:T-2"]),
    ("limit-duplicate-and-restated-fill", "limit",
     ["accept", "fill:50:1.00000:T-1", "fill:50:1.00000:T-1", "fill:50:1.00100:T-1",
      "fill:50:1.00200:T-2"]),
    ("limit-expired-late-fill", "limit",
     ["accept", "expire", "fill:40:1.00000:T-1", "expire", "expire"]),
    ("limit-zero-leaves-update", "limit",
     ["submit", "accept", "fill:40:1.00000:T-1", "update:40", "cancel"]),
    ("limit-reconciliation-close", "limit",
     ["accept", "fill:40:1.00000:T-1", "update:40:reconciliation", "cancel"]),
    ("limit-emulated-release", "limit",
     ["emulate", "update:90:price=1.00020", "release", "submit", "accept",
      "fill:90:1.00020:T-1"]),
    ("limit-denied", "limit", ["deny", "submit"]),
    ("limit-rejected", "limit", ["submit", "reject", "accept"]),
    ("limit-overfill", "limit", ["accept", "fill:70:1.00000:T-1", "fill:50:1.00000:T-2"]),
    ("limit-update-down-then-up", "limit",
     ["accept", "fill:30:1.00000:T-1", "pending_update", "update:50", "pending_update",
      "update:120", "fill:90:1.00000:T-2"]),
    ("market-filled", "market", ["submit", "accept", "fill:100:1.00000:T-1"]),
    ("market-invalid-update", "market",
     ["submit", "accept", "update:100:price=1.00000", "trigger", "fill:100:1.00000:T-1"]),
    ("market-external", "market", ["accept", "fill:60:1.00000:T-1", "fill:40:1.00010:T-2"]),
    ("stop-market-trigger-refused", "stop_market",
     ["submit", "accept", "trigger", "update:100:trigger=1.12000", "update:100:price=1.0",
      "fill:100:1.10500:T-1"]),
    ("stop-limit-lifecycle", "stop_limit",
     ["submit", "accept", "trigger", "pending_update", "update:100:price=1.00100:trigger=1.10100",
      "fill:50:1.00050:T-1", "pending_cancel", "fill:50:1.00100:T-2"]),
    ("stop-limit-pending-cancel-after-trigger", "stop_limit",
     ["submit", "accept", "pending_cancel", "trigger", "cancel_rejected", "cancel"]),
    ("limit-void-partial", "limit",
     ["submit", "accept", "fill:40:1.00000:T-1", "void:10:1.00000:T-1",
      "fill:60:1.00000:T-2", "fill:1:1.00000:T-3"]),
    ("limit-void-reopened", "limit",
     ["accept", "fill:40:1.00000:T-1", "void:10:1.00000:T-1:reopened",
      "fill:70:1.00010:T-2"]),
    ("limit-void-filled-order", "limit",
     ["accept", "fill:100:1.00000:T-1", "void:30:1.00000:T-1", "cancel",
      "fill:30:1.00000:T-2", "void:30:1.00000:T-1:reopened"]),
    ("limit-void-cumulative", "limit",
     ["accept", "fill:50:1.00000:T-1", "fill:20:0.99990:T-2", "void:10:1.00000:T-1",
      "void:10:1.00000:T-1", "void:5:1.00000:T-1", "void:60:1.00000:T-1",
      "void:0:1.00000:T-1", "void:20:1.00000:T-1", "void:20:0.99990:T-2"]),
    ("limit-void-unknown-trade", "limit",
     ["accept", "fill:60:1.00000:T-1", "void:40:1.00000:T-X", "fill:10:1.00000:T-2"]),
    ("limit-void-unknown-reopened", "limit",
     ["accept", "void:10:1.00000:T-X:reopened", "void:200:1.00000:T-X",
      "fill:10:1.00000:T-1"]),
    ("limit-void-after-cancel", "limit",
     ["accept", "fill:60:1.00000:T-1", "cancel", "void:20:1.00000:T-1:reopened",
      "fill:10:1.00000:T-2"]),
    ("limit-void-after-expire", "limit",
     ["accept", "fill:60:1.00000:T-1", "expire", "void:20:1.00000:T-1"]),
    ("limit-void-pending-update", "limit",
     ["accept", "fill:40:1.00000:T-1", "pending_update", "void:40:1.00000:T-1:reopened",
      "update:100", "fill:100:1.00000:T-2"]),
    ("limit-void-pending-cancel", "limit",
     ["accept", "fill:40:1.00000:T-1", "pending_cancel", "void:20:1.00000:T-1",
      "cancel_rejected", "cancel"]),
    ("limit-void-then-update", "limit",
     ["accept", "fill:40:1.00000:T-1", "void:10:1.00000:T-1", "update:80",
      "fill:30:1.00000:T-2"]),
    ("limit-void-reconciled", "limit",
     ["accept", "fill:40:1.00000:T-1", "void:40:1.00000:T-1:reconciliation",
      "void:40:1.00000:T-1:reopened:reconciliation"]),
    ("market-void-restated", "market",
     ["accept", "fill:50:1.00000:T-1", "fill:50:1.00100:T-1", "void:20:1.00100:T-1",
      "void:20:1.00000:T-1", "fill:50:1.00000:T-2"]),
    ("stop-market-void", "stop_market",
     ["submit", "accept", "fill:100:1.10500:T-1", "void:100:1.10500:T-1:reopened",
      "fill:100:1.10200:T-2"]),
    ("stop-limit-void-triggered", "stop_limit",
     ["submit", "accept", "trigger", "fill:40:1.00000:T-1", "void:40:1.00000:T-1:reopened",
      "fill:20:1.00000:T-2"]),
]


def new_order(kind):
    tif = m.TimeInForce.GTC
    if kind == "market":
        return m.MarketOrder(T, S, I, C, m.OrderSide.BUY, QTY, U, 0, tif, False, False)
    if kind == "limit":
        return m.LimitOrder(T, S, I, C, m.OrderSide.BUY, QTY, PX, tif, False, False, False, U, 0)
    if kind == "stop_market":
        return m.StopMarketOrder(T, S, I, C, m.OrderSide.BUY, QTY, TRIGGER,
                                 m.TriggerType.DEFAULT, tif, False, False, U, 0)
    if kind == "stop_limit":
        return m.StopLimitOrder(T, S, I, C, m.OrderSide.BUY, QTY, PX, TRIGGER,
                                m.TriggerType.DEFAULT, tif, False, False, False, U, 0)
    raise ValueError(kind)


def event(order, action, ts):
    name, *args = action.split(":")
    if name == "submit":
        return m.OrderSubmitted(T, S, I, C, A, U, ts, ts)
    if name == "accept":
        return m.OrderAccepted(T, S, I, C, V, A, U, ts, ts, False)
    if name == "reject":
        return m.OrderRejected(T, S, I, C, A, "TEST", U, ts, ts, False)
    if name == "deny":
        return m.OrderDenied(T, S, I, C, "TEST", U, ts, ts)
    if name == "emulate":
        return m.OrderEmulated(T, S, I, C, U, ts, ts)
    if name == "release":
        return m.OrderReleased(T, S, I, C, m.Price.from_str("1.00000"), U, ts, ts)
    if name == "cancel":
        return m.OrderCanceled(T, S, I, C, U, ts, ts, False)
    if name == "expire":
        return m.OrderExpired(T, S, I, C, U, ts, ts, False)
    if name == "trigger":
        return m.OrderTriggered(T, S, I, C, U, ts, ts, False)
    if name == "pending_update":
        return m.OrderPendingUpdate(T, S, I, C, A, U, ts, ts, False)
    if name == "pending_cancel":
        return m.OrderPendingCancel(T, S, I, C, A, U, ts, ts, False)
    if name == "modify_rejected":
        return m.OrderModifyRejected(T, S, I, C, "TEST", U, ts, ts, False)
    if name == "cancel_rejected":
        return m.OrderCancelRejected(T, S, I, C, "TEST", U, ts, ts, False)
    if name == "update":
        options = dict(a.split("=") if "=" in a else (a, "") for a in args[1:])
        price = options.get("price")
        trigger = options.get("trigger")
        return m.OrderUpdated(
            T, S, I, C, m.Quantity.from_str(args[0]), U, ts, ts, "reconciliation" in options,
            price=m.Price.from_str(price) if price else None,
            trigger_price=m.Price.from_str(trigger) if trigger else None,
        )
    if name == "void":
        qty, px, trade, *flags = args
        return m.OrderFillVoided(
            T, S, I, C, V, A, "CORRECTION-001", m.TradeId(trade), m.Quantity.from_str(qty),
            m.OrderSide.BUY, order.order_type, m.Price.from_str(px), m.Currency.from_str("USD"),
            m.LiquiditySide.MAKER, U, ts, ts, "reconciliation" in flags,
            is_reopened="reopened" in flags,
        )
    if name == "fill":
        qty, px, trade = args
        return m.OrderFilled(
            T, S, I, C, V, A, m.TradeId(trade), m.OrderSide.BUY, order.order_type,
            m.Quantity.from_str(qty), m.Price.from_str(px), m.Currency.from_str("USD"),
            m.LiquiditySide.MAKER, U, ts, ts, False,
        )
    raise ValueError(action)


def text(value):
    return "None" if value is None else str(value)


def row(case, kind, step, action, outcome, order):
    return "\t".join([
        case, kind, str(step), action, outcome, text(order.status).split(".")[-1],
        str(order.quantity), str(order.filled_qty), str(order.leaves_qty), text(order.avg_px),
        text(order.ts_closed), str(order),
    ])


def main():
    for case, kind, actions in CASES:
        order = new_order(kind)
        print(row(case, kind, 0, "new", "ok", order))
        for step, action in enumerate(actions, start=1):
            try:
                order.apply(event(order, action, step * 10))
                outcome = "ok"
            except Exception as e:  # the oracle raises RuntimeError and ValueError
                outcome = str(e)
            print(row(case, kind, step, action, outcome, order))


if __name__ == "__main__":
    main()
