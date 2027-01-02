# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/model/src/python/types/fixed.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The arithmetic and comparisons that Price, Quantity and Money share.

With its own type, adding and subtracting give that type and the rest a ``Decimal``. With a float
the result is a float; with an int, a ``Decimal`` or a string holding a number, a ``Decimal``.
"""

import math

from pumatrader._java import Wrapper
from pumatrader._java import call
from pumatrader._java import decimal_from_java
from pumatrader._java import decimal_to_java
from pumatrader._java import java_class

_Rounding = java_class("io.pumatrader.core.Decimal$RoundingStrategy")
_JRemainder = java_class("io.pumatrader.python.DecimalRemainder")


def _checked(result):
    if result is None:
        raise OverflowError("Fixed-point arithmetic overflow")
    return result


def _remainder(left, right):
    # Rust's %, which has the sign of the left side. fmod refuses an infinite left side.
    return math.nan if math.isinf(left) else math.fmod(left, right)


def _float_floor(value):
    return value if not math.isfinite(value) or value == int(value) else float(math.floor(value))


_FLOAT = {
    "add": lambda left, right: left + right,
    "sub": lambda left, right: left - right,
    "mul": lambda left, right: left * right,
    "truediv": lambda left, right: left / right,
    "floordiv": lambda left, right: _float_floor(left / right),
    "mod": _remainder,
}

_DECIMAL = {
    "add": lambda left, right: left.checkedAdd(right),
    "sub": lambda left, right: left.checkedSubtract(right),
    "mul": lambda left, right: left.checkedMultiply(right),
    "truediv": lambda left, right: left.checkedDivide(right),
    "floordiv": lambda left, right: _checked(left.checkedDivide(right)).roundDp(
        0, _Rounding.TO_NEGATIVE_INFINITY),
    "mod": lambda left, right: _JRemainder.of(left, right),
}

_DIVISIONS = {"truediv", "floordiv", "mod"}


def _arithmetic(operation, reflected):
    name = f"__{'r' if reflected else ''}{operation}__"
    on_floats = _FLOAT[operation]
    on_decimals = _DECIMAL[operation]
    divides = operation in _DIVISIONS
    keeps_type = operation in ("add", "sub")

    def method(self, other):
        if isinstance(other, float):
            mine = float(self)
            left, right = (other, mine) if reflected else (mine, other)
            if divides and right == 0.0:
                raise ZeroDivisionError("Division or modulo by zero")
            return on_floats(left, right)
        if type(other) is type(self):
            self._check_operand(other)
            if keeps_type:
                left, right = (other, self) if reflected else (self, other)
                return left._add(right) if operation == "add" else left._subtract(right)
            theirs = other._java.asDecimal()
        else:
            theirs = None if isinstance(other, FixedPoint) else decimal_to_java(other)
            if theirs is None:
                raise TypeError(f"Unsupported type for {name}, was `{type(other).__name__}`")
        mine = self._java.asDecimal()
        left, right = (theirs, mine) if reflected else (mine, theirs)
        if divides and right.isZero():
            raise ZeroDivisionError("Division or modulo by zero")
        return decimal_from_java(_checked(call(on_decimals, left, right)))

    method.__name__ = name
    return method


class FixedPoint(Wrapper):
    """The base of Price, Quantity and Money."""

    def _check_operand(self, other):
        pass

    def _add(self, other):
        return type(self).from_java(_checked(self._java.checkedAdd(other._java)))

    def _subtract(self, other):
        return type(self).from_java(_checked(self._java.checkedSubtract(other._java)))

    def _compare(self, other):
        """Negative, zero or positive, or None if they cannot be compared."""
        if type(other) is type(self):
            return self._java.compareTo(other._java)
        theirs = decimal_to_java(other)
        return None if theirs is None else self._java.asDecimal().compareTo(theirs)

    def __eq__(self, other):
        order = self._compare(other)
        return NotImplemented if order is None else order == 0

    def __lt__(self, other):
        order = self._compare(other)
        return NotImplemented if order is None else order < 0

    def __le__(self, other):
        order = self._compare(other)
        return NotImplemented if order is None else order <= 0

    def __gt__(self, other):
        order = self._compare(other)
        return NotImplemented if order is None else order > 0

    def __ge__(self, other):
        order = self._compare(other)
        return NotImplemented if order is None else order >= 0

    def __hash__(self):
        return self._java.hashCode()

    __add__ = _arithmetic("add", False)
    __radd__ = _arithmetic("add", True)
    __sub__ = _arithmetic("sub", False)
    __rsub__ = _arithmetic("sub", True)
    __mul__ = _arithmetic("mul", False)
    __rmul__ = _arithmetic("mul", True)
    __truediv__ = _arithmetic("truediv", False)
    __rtruediv__ = _arithmetic("truediv", True)
    __floordiv__ = _arithmetic("floordiv", False)
    __rfloordiv__ = _arithmetic("floordiv", True)
    __mod__ = _arithmetic("mod", False)
    __rmod__ = _arithmetic("mod", True)

    def __pos__(self):
        return self

    def __int__(self):
        return int(self.as_decimal())

    def __float__(self):
        return self._java.asDouble()

    def __round__(self, ndigits=None):
        digits = 0 if ndigits is None else ndigits
        if digits < 0:
            raise OverflowError("number too small to fit in target type")
        return decimal_from_java(
            self._java.asDecimal().roundDp(digits, _Rounding.MIDPOINT_NEAREST_EVEN))

    def __repr__(self):
        return self._java.toDebugString()

    def is_zero(self):
        """Whether the value is zero."""
        return self._java.isZero()

    def is_positive(self):
        """Whether the value is above zero."""
        return self._java.isPositive()

    def as_decimal(self):
        """The exact value as a ``Decimal``."""
        return decimal_from_java(self._java.asDecimal())

    def as_double(self):
        """The value as a float, which may round it."""
        return self._java.asDouble()

    def to_formatted_str(self):
        """The value with ``_`` between groups of three digits."""
        return self._java.toFormattedString()
