# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Writes how NautilusTrader's Python value types behave, for PumaTrader's PythonValuesOracleTest.

Each row is an expression, the type of its result and the result's repr, or the error it raises.
Run with: oracle/.venv/bin/python -I oracle/python_values.py
"""

import random
from decimal import Decimal as D

import nautilus_trader.model as model

NAMES = {name: getattr(model, name) for name in (
    "AggregationSource", "AggressorSide", "Bar", "BarAggregation", "BarSpecification", "BarType",
    "FundingRateUpdate", "IndexPriceUpdate", "MarkPriceUpdate", "TradeId", "TradeTick",
    "Currency", "CurrencyType", "InstrumentId", "Money", "OrderSide", "Price", "PriceType",
    "Quantity", "QuoteTick", "StrategyId", "Symbol", "TimeInForce", "Venue")}
NAMES["D"] = D

FIXED = """
repr(Currency.from_str("USD")) ; str(Currency.from_str("USD")) ; Currency.from_str("USD").name
Currency.from_str("USD").iso4217 ; Currency.from_str("BTC").currency_type ; Currency.from_str("ZZZ")
Currency.from_str("ZZZ", strict=True) ; Currency.from_str("USD") == Currency.from_str("USD")
Currency.from_str("USD") == "USD" ; Currency.is_fiat("USD") ; Currency.is_crypto("USD") ; Currency.is_fiat("ZZZ")
Currency("ABC", 3, 1, "Abc", CurrencyType.FIAT) ; Currency("ABC", -1, 1, "Abc", CurrencyType.FIAT)
OrderSide.BUY ; str(OrderSide.BUY) ; OrderSide.BUY.name ; OrderSide.SELL.value ; OrderSide.BUY == 1
OrderSide.BUY == "BUY" ; OrderSide.BUY != OrderSide.SELL ; hash(OrderSide.SELL) ; int(OrderSide.SELL)
OrderSide("buy") ; OrderSide(1) ; OrderSide("x") ; list(OrderSide.variants()) ; OrderSide.NO_ORDER_SIDE
OrderSide.BUY < OrderSide.SELL ; list(TimeInForce.variants()) ; [t.value for t in TimeInForce.variants()]
InstrumentId.from_str("BTC-PERPETUAL.DERIBIT") ; str(InstrumentId.from_str("A.B.C")) ; InstrumentId.from_str("A.B.C").symbol
InstrumentId(Symbol("A"), Venue("B")) ; InstrumentId("A", "B") ; InstrumentId.from_str("abc") ; InstrumentId.from_str(1)
InstrumentId.from_str("A.B") == "A.B" ; InstrumentId.from_str("A.B") < InstrumentId.from_str("A.C") ; InstrumentId.from_str("A.B").value
Symbol("") ; Symbol("A") ; StrategyId("abc") ; StrategyId("A-1") ; StrategyId(1) ; StrategyId("A-1") == "A-1"
StrategyId("A-1") == Venue("A-1") ; StrategyId("A-1") < StrategyId("B-1") ; StrategyId("A-1") >= StrategyId("A-1") ; StrategyId("A-1") < 1
Price("1", 2) ; Price(1, 2) ; Price(D("1.005"), 2) ; Price(1.0, -1) ; Price(1.0, 300) ; Price(float("nan"), 2) ; Price(1e30, 2) ; Price(None, 2)
Price.from_str("abc") ; Price.from_str("1e-3") ; Price.from_str("1_000.5") ; Price.from_str(1) ; Price.zero() ; Price.zero(3)
Price.from_int(-3) ; Price.from_int(3) ; Price.from_decimal(D("1.2300")) ; Price.from_decimal(1) ; Price.from_decimal(D("1E+3"))
Price.from_decimal("x") ; Price.from_decimal_dp(D("1.235"), 2) ; Price.from_decimal_dp(D("1.225"), 2) ; Price.from_mantissa_exponent(15, -1, 2)
Price.from_str("1234567.5").to_formatted_str() ; Price.from_str("1.5").checked_add(1) ; Price.from_str("1.5").checked_add(Price.from_str("0.25"))
Price.from_str("1.5").checked_sub(Price.from_str("2.25")) ; Price.from_str("0.0").is_zero() ; Price.from_str("-1").is_positive()
Quantity.from_int(-1) ; Quantity(-1.0, 0) ; Quantity.from_str("-1") ; Quantity.from_decimal(D(-1)) ; Quantity.from_int(7)
Quantity.from_str("2.5").saturating_sub(Quantity.from_str("9")) ; Quantity.from_str("2.5").checked_sub(Quantity.from_str("9"))
Money.from_str("1.5 USD") ; Money.from_str("1.5") ; Money.from_str_exact("1.555 USD") ; Money.from_decimal_exact(D("1.555"), Currency.from_str("USD"))
Money.from_decimal_exact(1, Currency.from_str("USD")) ; Money.from_decimal(D("1.555"), Currency.from_str("USD")) ; Money.zero(Currency.from_str("BTC"))
Money(1.0, "USD") ; Money(1.005, Currency.from_str("USD")) ; Money.from_str("1 USD") + Money.from_str("1 EUR") ; Money.from_str("1 USD") == Money.from_str("1 EUR")
Money.from_str("1 USD").checked_add(Money.from_str("1 EUR")) ; Money.from_str("1 USD").checked_sub(Money.from_str("1 EUR"))
Money.from_str("1234.5 USD").to_formatted_str() ; str(Money.from_str("1 USD")) ; Money.from_str("1 USD") == 1 ; Money.from_str("1 USD") < 1
Money.from_str("-1.5 USD") - Money.from_str("2 USD") ; Money.from_str("3 USD") * Money.from_str("1.5 USD") ; Money.from_str("3 USD") / Money.from_str("1.5 EUR")
""".replace("\n", " ; ").split(" ; ")

QUOTE = ('QuoteTick(InstrumentId.from_str("A.B"), Price.from_str("1.50"), Price.from_str("1.52"), '
         'Quantity.from_str("2"), Quantity.from_str("3"), 1, 2)')
QUOTES = [f"{prefix}{QUOTE}{suffix}" for prefix, suffix in (
    ("", ""), ("str(", ")"), ("", ".bid_price"), ("", ".ask_size"), ("", ".ts_event"),
    ("", ".instrument_id"), ("", ".extract_price(PriceType.ASK)"),
    ("", ".extract_price(PriceType.MID)"), ("", ".extract_price(PriceType.LAST)"),
    ("", f" == {QUOTE}"), ("", " == 1"))]


TRADE = ('TradeTick(InstrumentId.from_str("A.B"), Price.from_str("1.50"), Quantity.from_str("2"), '
         'AggressorSide.BUY, TradeId("7"), 1, 2)')
SPEC = "BarSpecification(5, BarAggregation.MINUTE, PriceType.LAST)"
TYPE = 'BarType.from_str("A.B-5-MINUTE-LAST-EXTERNAL")'
COMPOSITE = 'BarType.from_str("A.B-5-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL")'
BAR = (f'Bar({TYPE}, Price.from_str("1.5"), Price.from_str("2.5"), Price.from_str("0.5"), '
       'Price.from_str("2.0"), Quantity.from_str("9"), 1, 2)')
FUNDING = 'FundingRateUpdate(InstrumentId.from_str("A.B"), D("0.00010"), 1, 2, {})'
DATA = [f"{prefix}{value}{suffix}" for value, parts in (
    (TRADE, (("", ".price"), ("", ".size"), ("", ".aggressor_side"), ("", ".trade_id"),
             ("", ".ts_event"), ("", ".ts_init"), ("str(", ")"), ("", f" == {TRADE}"))),
    (SPEC, (("", ".step"), ("", ".aggregation"), ("", ".price_type"), ("", ".timedelta"),
            ("", ".is_time_aggregated()"), ("", ".is_threshold_aggregated()"),
            ("", ".is_information_aggregated()"), ("str(", ")"), ("", f" == {SPEC}"))),
    (TYPE, (("", ".instrument_id"), ("", ".aggregation_source"), ("", ".is_standard()"),
            ("", ".is_composite()"), ("", ".is_externally_aggregated()"),
            ("", ".is_internally_aggregated()"), ("str(", ")"), ("str(", ".spec)"),
            ("", f" == {TYPE}"), ("", ' == "x"'))),
    (COMPOSITE, (("str(", ")"), ("str(", ".standard())"), ("str(", ".composite())"),
                 ("", ".is_composite()"), ("", ".is_internally_aggregated()"))),
    (BAR, (("", ".open"), ("", ".high"), ("", ".low"), ("", ".close"), ("", ".volume"),
           ("", ".ts_event"), ("", ".ts_init"), ("str(", ")"), ("", f" == {BAR}"))),
    *((f'{kind}(InstrumentId.from_str("A.B"), Price.from_str("1.50"), 1, 2)',
       (("", ".instrument_id"), ("", ".value"), ("", ".ts_event"), ("", ".ts_init"),
        ("str(", ")"))) for kind in ("MarkPriceUpdate", "IndexPriceUpdate")),
    *((FUNDING.format(arguments), (("", ".rate"), ("", ".interval"), ("", ".next_funding_ns"),
                                   ("", ".ts_event"), ("", ".ts_init")))
      for arguments in ("", "interval=480", "interval=480, next_funding_ns=9")))
    for prefix, suffix in parts]
DATA += [
    "BarSpecification(0, BarAggregation.MINUTE, PriceType.LAST)",
    "BarSpecification(7, BarAggregation.MINUTE, PriceType.LAST)",
    "BarSpecification(-1, BarAggregation.MINUTE, PriceType.LAST)",
    "BarSpecification(100, BarAggregation.TICK, PriceType.MID).timedelta",
    "str(BarSpecification(100, BarAggregation.TICK, PriceType.MID))",
    "BarSpecification(1, BarAggregation.DAY, PriceType.BID).timedelta",
    "BarSpecification('1', BarAggregation.DAY, PriceType.BID)",
    'BarType.from_str("x")', "BarType.from_str(1)",
    'BarType.from_str("A.B-5-MINUTE-LAST-SOMEWHERE")',
    f'str(BarType(InstrumentId.from_str("A.B"), {SPEC}))',
    f'str(BarType(InstrumentId.from_str("A.B"), {SPEC}, AggregationSource.INTERNAL))',
    BAR.replace('"2.5"', '"0.1"'), BAR.replace('"0.5"', '"1.9"'),
    TRADE.replace('"2"', '"0"'), TRADE.replace('"7"', '""'), TRADE.replace("1, 2)", "-1, 2)"),
    *(f'FundingRateUpdate(InstrumentId.from_str("A.B"), {rate}, 1, 2).rate'
      for rate in ("0.1", "1", '"0.1"', '"x"', "None", "True", "1e-7", 'D("NaN")')),
    'MarkPriceUpdate(InstrumentId.from_str("A.B"), 1.5, 1, 2)',
]


def number(rng, signed):
    decimals = rng.choice((0, 0, 1, 2, 3, 5, 8, 9))
    digits = rng.randint(0, 10 ** rng.choice((1, 3, 6, 9)))
    sign = "-" if signed and rng.random() < 0.4 else ""
    return sign + str(D(digits).scaleb(-decimals)) if decimals <= 5 else (
        f"{sign}{digits // 10 ** decimals}.{digits % 10 ** decimals:0{decimals}d}")


def operand(rng, kind):
    if kind in ("Price", "Quantity"):
        return f'{kind}.from_str("{number(rng, kind == "Price")}")'
    if kind == "Money":
        return f'Money.from_str("{number(rng, True)} {rng.choice(("USD", "USD", "BTC"))}")'
    if kind == "D":
        return f'D("{number(rng, True)}")'
    if kind == "int":
        return f"({rng.randint(-1000, 1000)})"
    if kind == "float":
        return f"({rng.choice((0.0, 0.5, -1.25, 0.1, 3.0, 1e9, rng.uniform(-100, 100)))!r})"
    return rng.choice(('"1.5"', '"x"', "None", "True", "[]"))


def generated(rng):
    domain = ("Price", "Quantity", "Money")
    operators = ("+", "-", "*", "/", "//", "%", "==", "!=", "<", "<=", ">", ">=")
    for _ in range(4000):
        left = rng.choice(domain)
        right = rng.choice((left, left, "Price", "Quantity", "Money", "D", "D", "int", "float", "?"))
        pair = [operand(rng, left), operand(rng, right)]
        if rng.random() < 0.4:
            pair.reverse()
        yield f" {rng.choice(operators)} ".join(pair)
    for _ in range(600):
        value = operand(rng, rng.choice(domain))
        yield rng.choice(("-{}", "+{}", "abs({})", "int({})", "float({})", "round({})",
                          "round({}, 1)", "round({}, 4)", "repr({})", "str({})",
                          "{}.as_decimal()", "{}.as_double()", "{}.to_formatted_str()",
                          "{}.is_zero()", "{}.is_positive()")).format(value)


def main():
    print("expression\ttype\tresult")
    for expression in [*filter(None, FIXED), *QUOTES, *DATA, *generated(random.Random(8))]:
        try:
            value = eval(expression, dict(NAMES))
            row = type(value).__name__, repr(value)
        except Exception as e:
            row = "!" + type(e).__name__, str(e).replace("\n", " ")
        print(expression, *row, sep="\t")


if __name__ == "__main__":
    main()
