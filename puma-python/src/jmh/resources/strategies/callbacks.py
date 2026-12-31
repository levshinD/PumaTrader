# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The Python handlers of ``PythonCallbackBenchmark``. The Java ones do the same."""

from pumatrader.model import InstrumentId
from pumatrader.model import OrderSide
from pumatrader.model import Quantity
from pumatrader.trading import Strategy
from pumatrader.trading import StrategyConfig

BTC = InstrumentId.from_str("BTC-PERPETUAL.DERIBIT")
SIZE = Quantity.from_int(10)


class Quiet(StrategyConfig):
    def __new__(cls):
        return super().__new__(cls, log_events=False, log_commands=False)


class Empty(Strategy):
    def on_start(self):
        pass

    def on_quote(self, quote):
        pass


class Reads(Empty):
    def on_quote(self, quote):
        quote.ask_price - quote.bid_price


class Submits(Empty):
    def on_quote(self, quote):
        self.submit_order(self.order_factory.market(BTC, OrderSide.BUY, SIZE))
