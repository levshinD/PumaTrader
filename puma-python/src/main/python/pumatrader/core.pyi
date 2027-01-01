# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/python/nautilus_trader/core/__init__.pyi @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
from typing import Self


class UUID4:
    @property
    def value(self) -> str: ...
    def __new__(cls, value: str) -> Self: ...
    @classmethod
    def from_str(cls, value: str) -> UUID4: ...
