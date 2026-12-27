# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""
Builds market data values in NautilusTrader and writes what it makes of them, for
`DataStringsTest`.

Each row is `kind<TAB>input<TAB>expected`. `expected` is `ok:` and the results joined by `|`, or
`err:` and the error message. Inputs with several fields join them by `|`; `-` is no value.

    bar_spec  step|AGGREGATION|PRICE_TYPE      ok:display|interval_ns (`-` if not time based)
    bar_type  string                           ok:display|standard|composite|interval_ns
    quote     id|bid|ask|bid_size|ask_size|ts_event|ts_init
                                               ok:display|mid_price|mid_size
    trade     id|price|size|SIDE|trade_id|ts_event|ts_init      ok:display
    bar       bar_type|open|high|low|close|volume|ts_event|ts_init      ok:display
    mark      id|value|ts_event|ts_init        ok:display
    index     id|value|ts_event|ts_init        ok:display
    funding   id|rate|interval|next_funding_ns|ts_event|ts_init      ok:display

The wheel is built in high precision (16 decimals) and the Java model in standard precision (9).
Every price and size here has at most 8 decimals, so a midpoint (one more decimal) is exact in
both.

    oracle/.venv/bin/python -I oracle/data_strings.py \\
        > puma-model/src/test/resources/oracle/data-strings.tsv
"""

from decimal import Decimal

import nautilus_trader.model as m

U64_MAX = 2**64 - 1
# Timestamps are non-negative signed longs in Java (UnixNanos), so the largest is i64::MAX.
TS_MAX = 2**63 - 1

TIME_AGGREGATIONS = ["MILLISECOND", "SECOND", "MINUTE", "HOUR", "DAY", "WEEK", "MONTH", "YEAR"]
OTHER_AGGREGATIONS = [
    "TICK", "TICK_IMBALANCE", "TICK_RUNS", "VOLUME", "VOLUME_IMBALANCE", "VOLUME_RUNS", "VALUE",
    "VALUE_IMBALANCE", "VALUE_RUNS", "RENKO",
]
STEPS = [
    1, 2, 3, 4, 5, 6, 7, 8, 10, 12, 13, 15, 20, 24, 25, 30, 40, 50, 59, 60, 61, 100, 125, 200,
    250, 500, 999, 1000, 1001, 584, 585, 30500, 30501, 213503, 213504, 2**63 - 1, 2**63, U64_MAX,
]

BAR_TYPES = [
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-MARK-INTERNAL",
    "ETH-PERPETUAL.DERIBIT-100-TICK-LAST-INTERNAL",
    "ETH-PERPETUAL.DERIBIT-5-SECOND-BID-EXTERNAL",
    "BTC-27DEC24.DERIBIT-1-HOUR-MID-EXTERNAL",
    "BTC-27DEC24-100000-C.DERIBIT-1-DAY-ASK-EXTERNAL",
    "BTC-27DEC24-100000-P.DERIBIT-250-MILLISECOND-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-1-WEEK-INDEX-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-12-MONTH-LAST-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-6-MONTH-LAST-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-1-YEAR-LAST-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-1000000-VOLUME-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-10-VALUE_IMBALANCE-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-3-RENKO-MID-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-5-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-1-HOUR-LAST-INTERNAL@15-MINUTE-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-1000-TICK-LAST-INTERNAL@100-TICK-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-2-MINUTE-LAST-INTERNAL@60-MINUTE-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-2-MINUTE-LAST-INTERNAL@0-TICK-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-2-MINUTE-LAST-INTERNAL@1-MINUTE",
    "BTC-PERPETUAL.DERIBIT-2-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL@1-HOUR-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-2-MINUTE-LAST-INTERNAL@1-FOO-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-2-MINUTE-LAST-INTERNAL@1-MINUTE-FOO",
    "BTC-PERPETUAL.DERIBIT-2-MINUTE-LAST-INTERNAL@x-MINUTE-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-2-MINUTE-LAST-INTERNAL@",
    "BTC-PERPETUAL.DERIBIT-60-MINUTE-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-7-MINUTE-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-0-TICK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-30501-WEEK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-30500-WEEK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-213503-DAY-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-18446744073709551615-TICK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-18446744073709551616-TICK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-+1-TICK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-01-TICK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT--1-TICK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT- 1-TICK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-1.5-TICK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT--TICK-LAST-INTERNAL",
    "BTC-PERPETUAL.DERIBIT-1-minute-last-external",
    "BTC-PERPETUAL.DERIBIT-1-Minute-Last-External",
    "BTC-PERPETUAL.DERIBIT-1-MINUTES-LAST-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL-",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LASTX-EXTERNAL",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-BOTH",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST",
    "BTC-PERPETUAL-1-MINUTE-LAST-EXTERNAL",
    "BTCPERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL",
    ".DERIBIT-1-MINUTE-LAST-EXTERNAL",
    "BTC.-1-MINUTE-LAST-EXTERNAL",
    "-1-MINUTE-LAST-EXTERNAL",
    "1-MINUTE-LAST-EXTERNAL",
    "",
    "@",
    "----",
    "-----",
]


def result(fn):
    try:
        return "ok:" + "|".join(str(v) for v in fn())
    except Exception as e:  # noqa: BLE001 - every error is a row
        return "err:" + str(e)


def interval(spec):
    return spec.get_interval_ns() if spec.is_time_aggregated() else "-"


def bar_spec(step, aggregation):
    spec = m.BarSpecification(step, getattr(m.BarAggregation, aggregation), m.PriceType.LAST)
    return [spec, interval(spec)]


def bar_type(value):
    t = m.BarType.from_str(value)
    return [t, t.standard(), t.composite(), interval(t.spec)]


def price(value):
    return m.Price.from_str(value)


def qty(value):
    return m.Quantity.from_str(value)


def iid(value):
    return m.InstrumentId.from_str(value)


def quote(fields):
    i, bid, ask, bid_size, ask_size, ts_event, ts_init = fields
    q = m.QuoteTick(iid(i), price(bid), price(ask), qty(bid_size), qty(ask_size), int(ts_event),
                    int(ts_init))
    return [q, q.extract_price(m.PriceType.MID), q.extract_size(m.PriceType.MID)]


def trade(fields):
    i, px, size, side, trade_id, ts_event, ts_init = fields
    return [m.TradeTick(iid(i), price(px), qty(size), getattr(m.AggressorSide, side),
                        m.TradeId(trade_id), int(ts_event), int(ts_init))]


def bar(fields):
    t, o, h, low, c, v, ts_event, ts_init = fields
    return [m.Bar(m.BarType.from_str(t), price(o), price(h), price(low), price(c), qty(v),
                  int(ts_event), int(ts_init))]


def mark(fields):
    i, value, ts_event, ts_init = fields
    return [m.MarkPriceUpdate(iid(i), price(value), int(ts_event), int(ts_init))]


def index(fields):
    i, value, ts_event, ts_init = fields
    return [m.IndexPriceUpdate(iid(i), price(value), int(ts_event), int(ts_init))]


def funding(fields):
    i, rate, interval_minutes, next_ns, ts_event, ts_init = fields
    return [m.FundingRateUpdate(iid(i), Decimal(rate), int(ts_event), int(ts_init),
                                None if interval_minutes == "-" else int(interval_minutes),
                                None if next_ns == "-" else int(next_ns))]


QUOTES = [
    "BTC-PERPETUAL.DERIBIT|87000.5|87001.0|10|20|1|2",
    "BTC-PERPETUAL.DERIBIT|87000.5|87000.5|1000|1000|0|0",
    "ETH-PERPETUAL.DERIBIT|3000.05|3000.10|1|2|1700000000000000000|1700000000000000001",
    "BTC-27DEC24-100000-C.DERIBIT|0.0005|0.0010|5.0|7.5|1|1",
    "BTC-27DEC24-100000-P.DERIBIT|0.1235|0.1240|0.1|0.2|1|1",
    "BTC-PERPETUAL.DERIBIT|0.00000001|0.00000002|0.00000001|0.00000002|1|1",
    "BTC-PERPETUAL.DERIBIT|-0.00000003|-0.00000002|1|2|1|1",
    "BTC-PERPETUAL.DERIBIT|-0.5|0.5|1|1|1|1",
    "BTC-PERPETUAL.DERIBIT|0|0|0|0|0|0",
    f"BTC-PERPETUAL.DERIBIT|1|2|1|1|{TS_MAX}|{TS_MAX}",
    "BTC-PERPETUAL.DERIBIT|87000.5|87001.00|10|20|1|2",
    "BTC-PERPETUAL.DERIBIT|87000.5|87001.0|10|20.0|1|2",
    "BTC-PERPETUAL.DERIBIT|87001.0|87000.5|10|20|1|2",
]

TRADES = [
    "BTC-PERPETUAL.DERIBIT|87000.5|10|BUY|123456789|1|2",
    "BTC-PERPETUAL.DERIBIT|87000.5|10|SELL|BTC-123|1|2",
    "ETH-PERPETUAL.DERIBIT|3000.05|1|NO_AGGRESSOR|ETH-1|0|0",
    "BTC-27DEC24-100000-C.DERIBIT|0.0005|0.1|BUY|T-1|1|1",
    f"BTC-PERPETUAL.DERIBIT|1|1|BUY|T|{TS_MAX}|{TS_MAX}",
    "BTC-PERPETUAL.DERIBIT|87000.5|0|BUY|T|1|2",
    "BTC-PERPETUAL.DERIBIT|87000.5|0.000|SELL|T|1|2",
    "BTC-PERPETUAL.DERIBIT|-1.5|1|SELL|T|1|2",
]

BARS = [
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL|1.0|2.0|0.5|1.5|3|1|2",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL|1.0|1.0|1.0|1.0|0|1|2",
    "BTC-PERPETUAL.DERIBIT-5-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL|87000.5|87010.0|86990.5|87005.0"
    "|1250|300000000000|300000000001",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL|1.0|0.9|0.5|0.8|3|1|2",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL|1.0|2.0|2.5|1.5|3|1|2",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL|1.0|2.0|0.5|2.5|3|1|2",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL|1.0|2.0|0.5|0.4|3|1|2",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL|1.0|2.0|1.5|1.8|3|1|2",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL|1.0|0.9|1.5|2.0|3|1|2",
    "BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL|-1.0|-0.5|-2.0|-1.5|3|1|2",
]

PRICE_UPDATES = [
    "BTC-PERPETUAL.DERIBIT|87000.52|1|2",
    "ETH-PERPETUAL.DERIBIT|3000.0500|0|0",
    "BTC-27DEC24-100000-C.DERIBIT|0.00050000|1|1",
    "BTC-PERPETUAL.DERIBIT|-1.5|1|2",
    f"BTC-PERPETUAL.DERIBIT|1|{TS_MAX}|{TS_MAX}",
]

FUNDINGS = [
    "BTC-PERPETUAL.DERIBIT|0.00001234|-|-|1|2",
    "BTC-PERPETUAL.DERIBIT|-0.000100|480|5|1|2",
    "ETH-PERPETUAL.DERIBIT|0|60|-|1|2",
    "ETH-PERPETUAL.DERIBIT|1.0000000000000000000000000001|-|1000|1|2",
    f"BTC-PERPETUAL.DERIBIT|0.0001|65535|{TS_MAX}|{TS_MAX}|{TS_MAX}",
]


def main():
    rows = []
    for aggregation in TIME_AGGREGATIONS + OTHER_AGGREGATIONS:
        for step in [0, *STEPS]:
            rows.append(("bar_spec", f"{step}|{aggregation}|LAST",
                         result(lambda s=step, a=aggregation: bar_spec(s, a))))
    rows += [("bar_type", v, result(lambda v=v: bar_type(v))) for v in BAR_TYPES]
    kinds = [("quote", QUOTES, quote), ("trade", TRADES, trade), ("bar", BARS, bar),
             ("mark", PRICE_UPDATES, mark), ("index", PRICE_UPDATES, index),
             ("funding", FUNDINGS, funding)]
    for kind, inputs, fn in kinds:
        rows += [(kind, v, result(lambda v=v, fn=fn: fn(v.split("|")))) for v in inputs]
    for row in rows:
        if any("\t" in cell or "\n" in cell for cell in row):
            raise ValueError(f"cell holds a tab or newline: {row}")
        print("\t".join(row))


if __name__ == "__main__":
    main()
