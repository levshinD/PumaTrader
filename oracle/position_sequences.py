# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""
Runs scripted fill sequences through NautilusTrader's Position, for `PositionSequenceOracleTest`.

Each row is one fill of one case, with the position's state read after the fill:

    case  instrument  mark  step  action  side  entry  signed_qty  quantity  peak_qty  buy_qty
    sell_qty  avg_px_open  avg_px_close  cost_open  cost_close  qty_closed
    inverse_entry_notional_closed  realized_total  realized_return  commissions  unrealized_pnl
    total_pnl  notional  opening_order_id  closing_order_id  ts_opened  ts_closed  duration_ns
    event_count

An action is `buy|sell:QTY:PX[:COMMISSION:CURRENCY]`. Step N's fill has client order `O-N`, trade
`T-N`, an event ID built from N, and timestamps `N * 1_000_000_000`. Every case's position ID is
`P-1`.

`mark` is the price at which `unrealized_pnl`, `total_pnl` and `notional` are valued; they are
`-` while the position is flat. A `-` elsewhere means no value.

The wheel is built in high precision (16 decimals) and the Java model in standard precision (9),
so money is written as exact decimals and compared as follows:

- `realized_total` is the realized PnL plus its rounding remainder. That sum is exact Decimal
  arithmetic and the same in both precisions, so it is compared exactly.
- `unrealized_pnl`, `total_pnl` and `notional` are the wheel's values rounded to 16 decimals. The
  Java test rounds them half to even to 9 decimals. That is only safe when the 16-decimal value is
  not a tie at 9 decimals, so this script refuses to write one.

Instruments are named, and the Java test builds the same terms under the same names. Change
both together.

    oracle/.venv/bin/python -I oracle/position_sequences.py \\
        > puma-model/src/test/resources/oracle/position-sequences.tsv
"""

from decimal import Context, Decimal

import nautilus_trader.model as m
from nautilus_trader.core import UUID4

PRECISION = 16
# Wide enough for any rust_decimal value: the default context's 28 digits would round them.
EXACT = Context(prec=60)
EXPIRY_27MAR26 = 1_774_598_400_000_000_000  # 2026-03-27T08:00:00Z


def _instruments():
    btc, eth, usd, usdc = (m.Currency.from_str(c) for c in ("BTC", "ETH", "USD", "USDC"))
    return {
        "BTC-PERPETUAL": m.CryptoPerpetual(
            m.InstrumentId.from_str("BTC-PERPETUAL.DERIBIT"), m.Symbol("BTC-PERPETUAL"),
            btc, usd, btc, True, 1, 0, m.Price.from_str("0.5"), m.Quantity.from_str("10"),
            0, 0, multiplier=m.Quantity.from_str("1")),
        "ETH-PERPETUAL": m.CryptoPerpetual(
            m.InstrumentId.from_str("ETH-PERPETUAL.DERIBIT"), m.Symbol("ETH-PERPETUAL"),
            eth, usd, eth, True, 2, 0, m.Price.from_str("0.05"), m.Quantity.from_str("1"),
            0, 0, multiplier=m.Quantity.from_str("1")),
        "BTC_USDC-PERPETUAL": m.CryptoPerpetual(
            m.InstrumentId.from_str("BTC_USDC-PERPETUAL.DERIBIT"),
            m.Symbol("BTC_USDC-PERPETUAL"), btc, usdc, usdc, False, 1, 4,
            m.Price.from_str("0.5"), m.Quantity.from_str("0.0001"), 0, 0,
            multiplier=m.Quantity.from_str("1")),
        "BTC-27MAR26": m.CryptoFuture(
            m.InstrumentId.from_str("BTC-27MAR26.DERIBIT"), m.Symbol("BTC-27MAR26"),
            btc, usd, btc, True, 0, EXPIRY_27MAR26, 1, 0, m.Price.from_str("2.5"),
            m.Quantity.from_str("10"), 0, 0, multiplier=m.Quantity.from_str("1")),
    }


INSTRUMENTS = _instruments()

# (case, instrument, mark, actions)
CASES = [
    ("linear-long-profit", "BTC_USDC-PERPETUAL", "61250.0",
     ["buy:0.5:60000.0:15.0:USDC", "sell:0.5:61000.0:15.25:USDC"]),
    ("linear-long-loss", "BTC_USDC-PERPETUAL", "58000.0",
     ["buy:0.25:60000.5:7.5:USDC", "sell:0.25:58999.5:7.25:USDC"]),
    ("linear-short", "BTC_USDC-PERPETUAL", "59000.0",
     ["sell:0.4:60000.0:12.0:USDC", "buy:0.4:59500.0:11.9:USDC"]),
    ("linear-scale-in", "BTC_USDC-PERPETUAL", "60200.0",
     ["buy:0.1:60000.0:0.6:USDC", "buy:0.2:60100.5:1.2:USDC", "buy:0.3:59950.0:1.8:USDC",
      "sell:0.6:60300.0:3.6:USDC"]),
    ("linear-scale-out", "BTC_USDC-PERPETUAL", "60500.0",
     ["buy:1:60000.0:6.0:USDC", "sell:0.3:60400.0:1.8:USDC", "sell:0.3:60600.5:1.8:USDC",
      "sell:0.4:59800.0:2.4:USDC"]),
    ("linear-close-reopen", "BTC_USDC-PERPETUAL", "61000.0",
     ["buy:0.5:60000.0", "sell:0.5:60500.0", "sell:0.2:60800.0", "buy:0.2:60700.0"]),
    ("linear-reversal", "BTC_USDC-PERPETUAL", "60000.0",
     ["buy:1:60000.0:6.0:USDC", "sell:1.5:60300.0:9.0:USDC", "buy:0.5:60100.0:3.0:USDC"]),
    ("linear-foreign-commission", "BTC_USDC-PERPETUAL", "60250.0",
     ["buy:0.5:60000.0:0.0001:BTC", "buy:0.5:60100.0:2.5:USDC", "sell:1:60200.0:0.0002:BTC"]),
    ("linear-awkward-prices", "BTC_USDC-PERPETUAL", "60000.5",
     ["buy:0.0007:60000.5", "buy:0.0011:59999.5", "buy:0.0013:60001.0",
      "sell:0.0017:60003.5", "sell:0.0014:59998.0"]),
    ("inverse-long-profit", "BTC-PERPETUAL", "61500.0",
     ["buy:10000:60000.0:0.00008333:BTC", "sell:10000:61000.0:0.00008197:BTC"]),
    ("inverse-short-loss", "BTC-PERPETUAL", "62000.0",
     ["sell:25000:60000.0:0.00020833:BTC", "buy:25000:61500.5:0.00020325:BTC"]),
    ("inverse-scale-in", "BTC-PERPETUAL", "60000.0",
     ["buy:1000:60000.0", "buy:700:60500.5", "buy:1300:59500.5", "sell:3000:61000.0"]),
    ("inverse-scale-out", "BTC-PERPETUAL", "59000.0",
     ["sell:9000:60000.0", "buy:3000:59000.5", "buy:3000:58700.0", "buy:3000:60100.0"]),
    ("inverse-close-reopen", "BTC-PERPETUAL", "60300.0",
     ["buy:5000:60000.0", "sell:5000:60600.0", "sell:2000:60400.5", "buy:2000:60100.0"]),
    ("inverse-reversal", "BTC-PERPETUAL", "60000.0",
     ["buy:4000:60000.0", "sell:7000:61000.0", "buy:3000:60500.0"]),
    ("inverse-eth-commission", "ETH-PERPETUAL", "3050.00",
     ["buy:3000:3000.05:0.0005:ETH", "buy:1000:3010.35:0.00016609:ETH",
      "sell:4000:3075.15:0.00065:ETH"]),
    ("inverse-awkward-prices", "ETH-PERPETUAL", "2999.95",
     ["buy:7:2999.95", "buy:11:3001.15", "sell:13:3003.85", "buy:3:2997.05", "sell:8:3000.00"]),
    ("inverse-future", "BTC-27MAR26", "62500.0",
     ["buy:20000:62000.0:0.00016129:BTC", "sell:5000:63002.5", "sell:15000:61997.5"]),
]


def _dec(value):
    """A decimal string with no exponent and no trailing zeros."""
    text = format(value.normalize(EXACT), "f")
    return "0" if text in ("-0", "") else text


def _raw(raw):
    return _dec(Decimal(raw).scaleb(-PRECISION, EXACT))


def _money(money, refuse_tie=False):
    value = Decimal(money.raw).scaleb(-PRECISION, EXACT)
    if refuse_tie:
        tail = abs(money.raw) % 10 ** (PRECISION - 9)
        if tail == 5 * 10 ** (PRECISION - 10):
            raise ValueError(f"{money} is a tie at 9 decimals; change the case")
    return _dec(value)


def _opt(value, render):
    return "-" if value is None else render(value)


def _fill(instrument, step, action):
    parts = action.split(":")
    side = m.OrderSide.BUY if parts[0] == "buy" else m.OrderSide.SELL
    commission = None
    if len(parts) == 5:
        commission = m.Money.from_str_exact(f"{parts[3]} {parts[4]}")
    ts = step * 1_000_000_000
    return m.OrderFilled(
        m.TraderId("TRADER-001"), m.StrategyId("S-001"), instrument.id,
        m.ClientOrderId(f"O-{step}"), m.VenueOrderId(f"V-{step}"), m.AccountId("DERIBIT-001"),
        m.TradeId(f"T-{step}"), side, m.OrderType.MARKET, m.Quantity.from_str(parts[1]),
        m.Price.from_str(parts[2]), instrument.quote_currency, m.LiquiditySide.TAKER,
        UUID4.from_str(f"00000000-0000-4000-8000-{step:012d}"), ts, ts, False,
        position_id=m.PositionId("P-1"), commission=commission)


def _row(case, name, mark_text, step, action, position):
    state = position.to_dict()
    mark = m.Price.from_str(mark_text)
    flat = position.is_closed
    remainder = Decimal(state["realized_pnl_remainder"])
    realized = position.realized_pnl
    realized_total = EXACT.add(
        remainder, Decimal(realized.raw).scaleb(-PRECISION, EXACT) if realized else 0)
    commissions = ";".join(
        f"{_money(c)} {c.currency.code}" for c in position.commissions()) or "-"
    return [
        case, name, mark_text, str(step), action,
        state["side"], state["entry"], _dec(Decimal(state["signed_qty"])),
        _raw(position.quantity.raw), _raw(position.peak_qty.raw),
        _dec(Decimal(state["buy_qty"])), _dec(Decimal(state["sell_qty"])),
        _dec(position.avg_px_open), _opt(position.avg_px_close, _dec),
        _dec(Decimal(state["cost_open"])), _dec(Decimal(state["cost_close"])),
        _dec(Decimal(state["qty_closed"])),
        _dec(Decimal(state.get("inverse_entry_notional_closed", "0"))),
        _dec(realized_total), repr(position.realized_return), commissions,
        "-" if flat else _money(position.unrealized_pnl(mark), refuse_tie=True),
        "-" if flat else _money(position.total_pnl(mark), refuse_tie=True),
        "-" if flat else _money(position.notional_value(mark), refuse_tie=True),
        state["opening_order_id"], _opt(state["closing_order_id"], str),
        str(state["ts_opened"]), _opt(state["ts_closed"], str), str(state["duration_ns"]),
        str(position.event_count),
    ]


def main():
    for case, name, mark, actions in CASES:
        instrument = INSTRUMENTS[name]
        position = None
        for step, action in enumerate(actions, start=1):
            fill = _fill(instrument, step, action)
            if position is None:
                position = m.Position(instrument, fill)
            else:
                position.apply(fill)
            print("\t".join(_row(case, name, mark, step, action, position)))


if __name__ == "__main__":
    main()
