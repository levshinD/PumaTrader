# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/common/src/python/logging.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The logger and the component states, which ``pumatrader.common`` exports."""

from pumatrader._java import Wrapper
from pumatrader._java import check_type
from pumatrader._java import enum

ComponentState = enum(
    "ComponentState", "pumatrader.common", "io.pumatrader.common.component.ComponentState")


class Logger(Wrapper):
    """A component's log. Each line has the engine's time and the component's name."""

    def trace(self, message):
        """Logs at the lowest level."""
        self._java.trace(check_type(message, str))

    def debug(self, message):
        """Logs a detail for finding faults."""
        self._java.debug(check_type(message, str))

    def info(self, message):
        """Logs normal progress."""
        self._java.info(check_type(message, str))

    def warning(self, message):
        """Logs something unexpected that the component can handle."""
        self._java.warn(check_type(message, str))

    def error(self, message):
        """Logs a failure."""
        self._java.error(check_type(message, str))
