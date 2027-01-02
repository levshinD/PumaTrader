# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/model/src/python/instruments/mod.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The instruments, which ``pumatrader.model`` exports. They are immutable."""

import datetime
from decimal import Decimal

from pumatrader._java import Constant
from pumatrader._java import Value
from pumatrader._java import call
from pumatrader._java import check_type
from pumatrader._java import class_name
from pumatrader._java import decimal_from_java
from pumatrader._java import decimal_to_java
from pumatrader._java import to_float
from pumatrader._java import to_java
from pumatrader._java import to_unsigned
from pumatrader._java import unwrap
from pumatrader._java import unwrap_long
from pumatrader._types import AssetClass
from pumatrader._types import Currency
from pumatrader._types import ExerciseStyle
from pumatrader._types import InstrumentClass
from pumatrader._types import InstrumentId
from pumatrader._types import Money
from pumatrader._types import OptionKind
from pumatrader._types import OptionPremiumStyle
from pumatrader._types import Price
from pumatrader._types import Quantity
from pumatrader._types import SettlementType
from pumatrader._types import Symbol

_EPOCH = datetime.datetime(1970, 1, 1, tzinfo=datetime.UTC)


class Instrument(Value):
    """The base of the instruments. Two are equal if their IDs are."""

    id = Constant("id", InstrumentId.from_java)
    raw_symbol = Constant("rawSymbol", Symbol.from_java)
    type_name = Constant("getClass", lambda java: java.java_name.rpartition(".")[2])
    asset_class = Constant("assetClass", AssetClass.from_java)
    instrument_class = Constant("instrumentClass", InstrumentClass.from_java)
    quote_currency = Constant("quoteCurrency", Currency.from_java)
    settlement_currency = Constant("settlementCurrency", Currency.from_java)
    is_inverse = Constant("isInverse")
    is_quanto = Constant("isQuanto")
    price_precision = Constant("pricePrecision")
    size_precision = Constant("sizePrecision")
    price_increment = Constant("priceIncrement", Price.from_java)
    size_increment = Constant("sizeIncrement", Quantity.from_java)
    multiplier = Constant("multiplier", Quantity.from_java)
    lot_size = Constant("lotSize", unwrap(Quantity.from_java))
    max_quantity = Constant("maxQuantity", unwrap(Quantity.from_java))
    min_quantity = Constant("minQuantity", unwrap(Quantity.from_java))
    max_notional = Constant("maxNotional", unwrap(Money.from_java))
    min_notional = Constant("minNotional", unwrap(Money.from_java))
    max_price = Constant("maxPrice", unwrap(Price.from_java))
    min_price = Constant("minPrice", unwrap(Price.from_java))
    margin_init = Constant("marginInit", decimal_from_java)
    margin_maint = Constant("marginMaint", decimal_from_java)
    ts_event = Constant("tsEvent")
    ts_init = Constant("tsInit")

    @property
    def symbol(self):
        """The symbol of the ID."""
        return self.id.symbol

    @property
    def venue(self):
        """The venue of the ID."""
        return self.id.venue

    def make_price(self, value):
        """A price with this instrument's precision, from a float or a ``Decimal``."""
        return Price.from_java(call(self._java.makePrice, _number(value)))

    def make_qty(self, value, round_down=False):
        """A quantity with this instrument's precision, from a float or a ``Decimal``."""
        return Quantity.from_java(
            call(self._java.makeQty, _number(value), check_type(round_down, bool)))

    def next_bid_price(self, value, num_ticks=0):
        """The price ``num_ticks`` below the nearest one at or under ``value``, or None."""
        return _price_or_none(
            call(self._java.nextBidPrice, to_float(value), to_unsigned(num_ticks, 31)))

    def next_ask_price(self, value, num_ticks=0):
        """The price ``num_ticks`` above the nearest one at or over ``value``, or None."""
        return _price_or_none(
            call(self._java.nextAskPrice, to_float(value), to_unsigned(num_ticks, 31)))

    def next_bid_prices(self, value, num_ticks=100):
        """Up to ``num_ticks`` prices going down from ``value``, as ``Decimal``."""
        prices = call(self._java.nextBidPrices, to_float(value), to_unsigned(num_ticks, 31))
        return [Price.from_java(price).as_decimal() for price in prices]

    def next_ask_prices(self, value, num_ticks=100):
        """Up to ``num_ticks`` prices going up from ``value``, as ``Decimal``."""
        prices = call(self._java.nextAskPrices, to_float(value), to_unsigned(num_ticks, 31))
        return [Price.from_java(price).as_decimal() for price in prices]

    def notional_value(self, quantity, price, use_quote_for_inverse=False):
        """The value of a quantity at a price."""
        return Money.from_java(call(
            self._java.calculateNotionalValue, to_java(quantity, Quantity), to_java(price, Price),
            check_type(use_quote_for_inverse, bool)))

    def __repr__(self):
        return f"{type(self).__name__}({self.id})"


class CryptoPerpetual(Instrument):
    """A perpetual swap."""

    base_currency = Constant("baseCurrency", unwrap(Currency.from_java))


class _Expiring(Instrument):
    """What a future and an option share."""

    underlying = Constant("underlyingCurrency", Currency.from_java)
    activation_ns = Constant("activationNs", unwrap_long)
    expiration_ns = Constant("expirationNs", unwrap_long)

    @property
    def activation_utc(self):
        """When trading starts."""
        return _utc(self.activation_ns)

    @property
    def expiration_utc(self):
        """When the contract expires."""
        return _utc(self.expiration_ns)


class CryptoFuture(_Expiring):
    """A future with an expiry."""


class CryptoOption(_Expiring):
    """An option."""

    underlying_instrument_id = Constant("underlyingInstrumentId", unwrap(InstrumentId.from_java))
    option_kind = Constant("optionKind", unwrap(OptionKind.from_java))
    strike_price = Constant("strikePrice", unwrap(Price.from_java))
    strike_currency = Constant("strikeCurrency", unwrap(Currency.from_java))
    premium_style = Constant("premiumStyle", unwrap(OptionPremiumStyle.from_java))
    exercise_style = Constant("exerciseStyle", unwrap(ExerciseStyle.from_java))
    settlement_type = Constant("settlementType", unwrap(SettlementType.from_java))


_CLASSES = {cls.__name__: cls for cls in (CryptoPerpetual, CryptoFuture, CryptoOption)}


def instrument_from_java(java):
    """The wrapper of an instrument, of the class of its kind."""
    return _CLASSES[class_name(java)].from_java(java)


def _number(value):
    if isinstance(value, Decimal):
        number = decimal_to_java(value)
        if number is None:
            raise ValueError(f"Not a number: {value}")
        return number
    return to_float(value)


def _price_or_none(java):
    return unwrap(Price.from_java)(java)


def _utc(nanos):
    return _EPOCH + datetime.timedelta(microseconds=nanos // 1000)
