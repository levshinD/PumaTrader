# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/model/src/python/mod.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The domain model: identifiers, value types, enums, market data and orders.

``Price``, ``Quantity`` and ``Money`` are exact: the engine's integers, with its arithmetic. Their
``raw`` value has 9 decimals.
"""

from decimal import Decimal

from pumatrader._fixed import FixedPoint
from pumatrader._java import Constant
from pumatrader._java import Live
from pumatrader._java import Ordered
from pumatrader._java import Value
from pumatrader._java import Wrapper
from pumatrader._java import call
from pumatrader._java import check_type
from pumatrader._java import decimal_from_java
from pumatrader._java import decimal_to_java
from pumatrader._java import enum
from pumatrader._java import java_class
from pumatrader._java import to_float
from pumatrader._java import to_java
from pumatrader._java import to_signed
from pumatrader._java import to_unsigned

_JCurrency = java_class("io.pumatrader.model.types.Currency")
_JInstrumentId = java_class("io.pumatrader.model.identifiers.InstrumentId")
_JMoney = java_class("io.pumatrader.model.types.Money")
_JPrice = java_class("io.pumatrader.model.types.Price")
_JQuantity = java_class("io.pumatrader.model.types.Quantity")
_JQuoteTick = java_class("io.pumatrader.model.data.QuoteTick")

# -- Enums ----------------------------------------------------------------------------------------

CurrencyType = enum("CurrencyType", __name__)
OmsType = enum("OmsType", __name__)
OrderSide = enum("OrderSide", __name__, none_alias="NO_ORDER_SIDE")
OrderStatus = enum("OrderStatus", __name__)
OrderType = enum("OrderType", __name__)
PriceType = enum("PriceType", __name__)
TimeInForce = enum("TimeInForce", __name__)

# -- Identifiers ----------------------------------------------------------------------------------


class _Identifier(Ordered):
    """The base of the identifiers that are one string."""

    def __init_subclass__(cls):
        cls._java_class = java_class(f"io.pumatrader.model.identifiers.{cls.__name__}")

    def __new__(cls, value):
        return cls.from_java(call(cls._java_class, check_type(value, str)))

    value = Constant("value")

    @classmethod
    def from_str(cls, value):
        """The identifier with this value."""
        return cls(value)

    def __repr__(self):
        return f"{type(self).__name__}('{self.value}')"

    def __reduce__(self):
        return type(self), (self.value,)


class TraderId(_Identifier):
    """A trader's ID, such as ``TRADER-001``."""


class StrategyId(_Identifier):
    """A strategy's ID, such as ``EMACross-000``. The part after the last ``-`` is its tag."""


class AccountId(_Identifier):
    """An account's ID, such as ``DERIBIT-001``."""


class ClientId(_Identifier):
    """The ID of a data or execution client."""


class ClientOrderId(_Identifier):
    """The ID that the engine gives an order."""


class VenueOrderId(_Identifier):
    """The ID that the venue gives an order."""


class OrderListId(_Identifier):
    """The ID of a list of orders."""


class PositionId(_Identifier):
    """A position's ID."""


class TradeId(_Identifier):
    """A trade's ID."""


class ExecAlgorithmId(_Identifier):
    """An execution algorithm's ID."""


class Symbol(_Identifier):
    """An instrument's symbol at its venue."""


class Venue(_Identifier):
    """A trading venue."""


class InstrumentId(Ordered):
    """A symbol and its venue, such as ``BTC-PERPETUAL.DERIBIT``."""

    def __new__(cls, symbol, venue):
        return cls.from_java(call(_JInstrumentId, to_java(symbol, Symbol), to_java(venue, Venue)))

    symbol = Constant("symbol", Symbol.from_java)
    venue = Constant("venue", Venue.from_java)
    value = Constant("toString")

    @classmethod
    def from_str(cls, value):
        """The ID with this text. The last ``.`` separates the symbol from the venue."""
        return cls.from_java(call(_JInstrumentId.parse, check_type(value, str)))

    def is_synthetic(self):
        """Whether the engine makes this instrument from others."""
        return self._java.isSynthetic()

    def __repr__(self):
        return f"InstrumentId('{self.value}')"

    def __reduce__(self):
        return InstrumentId.from_str, (self.value,)


# -- Value types ----------------------------------------------------------------------------------


class Currency(Value):
    """A currency. Two are equal if their codes are."""

    def __new__(cls, code, precision, iso4217, name, currency_type):
        return cls.from_java(call(
            _JCurrency, check_type(code, str), to_unsigned(precision, 8), to_unsigned(iso4217, 16),
            check_type(name, str), to_java(currency_type, CurrencyType)))

    code = Constant("code")
    precision = Constant("precision", int)
    iso4217 = Constant("iso4217")
    name = Constant("name")
    currency_type = Constant("currencyType", CurrencyType.from_java)

    @classmethod
    def from_str(cls, value, strict=False):
        """The currency with this code.

        An unknown code gives a crypto currency with 8 decimals, or an error if ``strict``.
        """
        try:
            return cls.from_java(call(_JCurrency.fromCode, check_type(value, str)))
        except ValueError:
            if strict:
                raise
            return cls(value, 8, 0, value, CurrencyType.CRYPTO)

    @staticmethod
    def is_fiat(code):
        """Whether the code is a fiat currency's."""
        return call(_JCurrency.isFiat, check_type(code, str))

    @staticmethod
    def is_crypto(code):
        """Whether the code is a crypto currency's."""
        return call(_JCurrency.isCrypto, check_type(code, str))

    @staticmethod
    def is_commodity_backed(code):
        """Whether the code is a commodity-backed currency's."""
        return call(_JCurrency.isCommodityBacked, check_type(code, str))

    @staticmethod
    def register(currency, overwrite=False):
        """Makes the currency available by its code, to the whole process."""
        call(_JCurrency.register, to_java(currency, Currency), overwrite, error=RuntimeError)

    def __repr__(self):
        return self._java.toDebugString()

    def __reduce__(self):
        return Currency, (self.code, self.precision, self.iso4217, self.name, self.currency_type)


def _required_decimal(value):
    java = decimal_to_java(value)
    if java is None:
        raise ValueError(f"Invalid decimal value '{value}'")
    return java


class _Precise(FixedPoint):
    """What Price and Quantity share."""

    def __new__(cls, value, precision):
        return cls.from_java(call(cls._java_class.of, to_float(value), to_unsigned(precision, 8)))

    raw = Constant("raw")
    precision = Constant("precision", int)

    @staticmethod
    def _to_raw(value):
        return to_signed(value, 64)

    @classmethod
    def from_raw(cls, raw, precision):
        """The value ``raw`` / 10^9, shown with ``precision`` decimals."""
        return cls.from_java(call(cls._java_class.fromRaw, cls._to_raw(raw),
                                  to_unsigned(precision, 8)))

    @classmethod
    def zero(cls, precision=0):
        """Zero, shown with ``precision`` decimals."""
        return cls.from_java(call(cls._java_class.zero, to_unsigned(precision, 8)))

    @classmethod
    def from_int(cls, value):
        """A whole number, not negative, with no decimals."""
        return cls.from_java(
            call(cls._java_class.of, float(to_unsigned(value, 64)), 0))

    @classmethod
    def from_str(cls, value):
        """The number in ``value``, with as many decimals as it shows."""
        return cls.from_java(call(cls._java_class.parse, check_type(value, str)))

    @classmethod
    def from_decimal(cls, decimal):
        """The value of a ``Decimal``, with as many decimals as it has."""
        return cls.from_java(call(cls._java_class.fromDecimal, _required_decimal(decimal)))

    @classmethod
    def from_decimal_dp(cls, decimal, precision):
        """The value of a ``Decimal``, rounded half to even to ``precision`` decimals."""
        return cls.from_java(call(cls._java_class.fromDecimalDp, _required_decimal(decimal),
                                  to_unsigned(precision, 8)))

    @classmethod
    def from_mantissa_exponent(cls, mantissa, exponent, precision):
        """The value ``mantissa`` × 10^``exponent``, with ``precision`` decimals."""
        return cls.from_java(call(
            cls._java_class.fromMantissaExponent, cls._to_raw(mantissa), to_signed(exponent, 8),
            to_unsigned(precision, 8)))

    def checked_add(self, other):
        """The sum, or None if it is out of range."""
        result = self._java.checkedAdd(to_java(other, type(self)))
        return None if result is None else type(self).from_java(result)

    def checked_sub(self, other):
        """The difference, or None if it is out of range."""
        result = self._java.checkedSubtract(to_java(other, type(self)))
        return None if result is None else type(self).from_java(result)

    def __reduce__(self):
        return type(self).from_raw, (self.raw, self.precision)


class Price(_Precise):
    """An exact price, which can be negative."""

    _java_class = _JPrice

    def __neg__(self):
        return Price.from_java(self._java.negate())

    def __abs__(self):
        return -self if self._java.isNegative() else self


class Quantity(_Precise):
    """An exact quantity, never negative."""

    _java_class = _JQuantity

    @staticmethod
    def _to_raw(value):
        return to_unsigned(value, 63)

    def _subtract(self, other):
        if self._java.compareTo(other._java) < 0:
            raise ValueError(
                f"Quantity subtraction would result in negative value: {self} - {other}")
        return super()._subtract(other)

    def __neg__(self):
        return -self.as_decimal()

    def __abs__(self):
        return self

    def saturating_sub(self, other):
        """The difference, or zero if ``other`` is larger."""
        return Quantity.from_java(self._java.saturatingSubtract(to_java(other, Quantity)))


class Money(FixedPoint):
    """An exact amount of a currency."""

    def __new__(cls, amount, currency):
        return cls.from_java(call(_JMoney.of, to_float(amount), to_java(currency, Currency)))

    raw = Constant("raw")
    currency = Constant("currency", Currency.from_java)

    def _check_operand(self, other):
        if self.currency != other.currency:
            raise ValueError(
                f"Currency mismatch: {self.currency.code} vs {other.currency.code}")

    def _compare(self, other):
        if type(other) is not Money:
            return None
        if self.currency != other.currency:
            raise ValueError("Cannot compare Money with different currencies: "
                             f"{self.currency.code} vs {other.currency.code}")
        return self._java.compareTo(other._java)

    @classmethod
    def zero(cls, currency):
        """No money, in this currency."""
        return cls.from_java(call(_JMoney.zero, to_java(currency, Currency)))

    @classmethod
    def from_raw(cls, raw, currency):
        """The amount ``raw`` / 10^9."""
        return cls.from_java(call(_JMoney.fromRaw, to_signed(raw, 64), to_java(currency, Currency)))

    @classmethod
    def from_decimal(cls, value, currency):
        """The amount of a ``Decimal``, rounded to the currency's decimals."""
        return cls.from_java(
            call(_JMoney.fromDecimal, _required_decimal(value), to_java(currency, Currency)))

    @classmethod
    def from_str(cls, value):
        """The money in a text such as ``1.50 USD``, rounded to the currency's decimals."""
        return cls.from_java(call(_JMoney.parse, check_type(value, str)))

    @classmethod
    def from_decimal_exact(cls, value, currency):
        """The amount of a ``Decimal``, never rounded."""
        if not isinstance(value, Decimal):
            raise TypeError("value must be a Decimal")
        return cls.from_java(
            call(_JMoney.fromDecimalExact, _required_decimal(value), to_java(currency, Currency)))

    @classmethod
    def from_str_exact(cls, value):
        """The money in a text such as ``1.50 USD``, never rounded."""
        return cls.from_java(call(_JMoney.parseExact, check_type(value, str)))

    def checked_add(self, other):
        """The sum, or None if it is out of range."""
        theirs = to_java(other, Money)
        if self.currency != other.currency:
            raise ValueError(f"Currency mismatch: cannot add {other.currency.code} to "
                             f"{self.currency.code}")
        result = self._java.checkedAdd(theirs)
        return None if result is None else Money.from_java(result)

    def checked_sub(self, other):
        """The difference, or None if it is out of range."""
        theirs = to_java(other, Money)
        if self.currency != other.currency:
            raise ValueError(f"Currency mismatch: cannot subtract {other.currency.code} from "
                             f"{self.currency.code}")
        result = self._java.checkedSubtract(theirs)
        return None if result is None else Money.from_java(result)

    def __neg__(self):
        return Money.from_java(self._java.negate())

    def __abs__(self):
        return Money.from_java(self._java.abs())

    def __reduce__(self):
        return Money.from_raw, (self.raw, self.currency)


# -- Market data ----------------------------------------------------------------------------------


class QuoteTick(Value):
    """The best bid and ask of an instrument."""

    def __new__(cls, instrument_id, bid_price, ask_price, bid_size, ask_size, ts_event, ts_init):
        return cls.from_java(call(
            _JQuoteTick, to_java(instrument_id, InstrumentId), to_java(bid_price, Price),
            to_java(ask_price, Price), to_java(bid_size, Quantity), to_java(ask_size, Quantity),
            to_unsigned(ts_event, 63), to_unsigned(ts_init, 63)))

    instrument_id = Constant("instrumentId", InstrumentId.from_java)
    bid_price = Constant("bidPrice", Price.from_java)
    ask_price = Constant("askPrice", Price.from_java)
    bid_size = Constant("bidSize", Quantity.from_java)
    ask_size = Constant("askSize", Quantity.from_java)
    ts_event = Constant("tsEvent")
    ts_init = Constant("tsInit")

    def extract_price(self, price_type):
        """The bid, ask or mid price."""
        return Price.from_java(call(self._java.extractPrice, to_java(price_type, PriceType)))

    def extract_size(self, price_type):
        """The bid or ask size, or their average for the mid."""
        return Quantity.from_java(call(self._java.extractSize, to_java(price_type, PriceType)))

    def __repr__(self):
        return f"QuoteTick({self})"

    def __reduce__(self):
        return QuoteTick, (self.instrument_id, self.bid_price, self.ask_price, self.bid_size,
                           self.ask_size, self.ts_event, self.ts_init)


# -- Orders ---------------------------------------------------------------------------------------


class _Order(Wrapper):
    """A read-only, live view of an order: it shows every later event."""

    trader_id = Constant("traderId", TraderId.from_java)
    strategy_id = Constant("strategyId", StrategyId.from_java)
    instrument_id = Constant("instrumentId", InstrumentId.from_java)
    client_order_id = Constant("clientOrderId", ClientOrderId.from_java)
    side = Constant("orderSide", OrderSide.from_java)
    order_type = Constant("orderType", OrderType.from_java)
    time_in_force = Constant("timeInForce", TimeInForce.from_java)
    is_reduce_only = Constant("isReduceOnly")
    ts_init = Constant("tsInit")
    is_quote_quantity = Live("isQuoteQuantity")
    status = Live("status", OrderStatus.from_java)
    quantity = Live("quantity", Quantity.from_java)
    filled_qty = Live("filledQty", Quantity.from_java)
    leaves_qty = Live("leavesQty", Quantity.from_java)
    avg_px = Live("avgPx", decimal_from_java)
    venue_order_id = Live("venueOrderId", VenueOrderId.from_java)
    position_id = Live("positionId", PositionId.from_java)
    account_id = Live("accountId", AccountId.from_java)
    ts_last = Live("tsLast")
    tags = Constant("tags", list)

    def __eq__(self, other):
        if type(other) is not type(self):
            return NotImplemented
        return self.client_order_id == other.client_order_id

    def __hash__(self):
        return hash(self.client_order_id)

    def __repr__(self):
        return str(self)


class MarketOrder(_Order):
    """An order to trade at once at the best price. Make one with the strategy's order factory."""
