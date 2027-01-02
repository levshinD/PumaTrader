# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/core/src/python/uuid.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Basic types of the engine."""

from pumatrader._java import Constant
from pumatrader._java import Value
from pumatrader._java import call
from pumatrader._java import check_type
from pumatrader._java import java_class

_JUuid = java_class("io.pumatrader.core.UUID4")


class UUID4(Value):
    """A unique ID. The engine makes them from a seed, so that runs repeat."""

    def __new__(cls, value):
        return cls.from_str(value)

    value = Constant("toString")

    @classmethod
    def from_str(cls, value):
        """The ID with this text."""
        return cls.from_java(call(_JUuid.parse, check_type(value, str)))

    def __repr__(self):
        return f"UUID4({self.value})"

    def __reduce__(self):
        return UUID4.from_str, (self.value,)
