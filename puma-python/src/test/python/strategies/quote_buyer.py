# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Buys when the spread is narrow. ``PythonStrategyTest`` has the same strategy in Java."""

from pumatrader.config import StrategyConfig
from pumatrader.model import OrderSide
from pumatrader.trading import Strategy


class QuoteBuyerConfig(StrategyConfig):
    def __init__(self, *, instrument_id, trade_size, max_spread, **_kwargs):
        super().__init__()
        self.instrument_id = instrument_id
        self.trade_size = trade_size
        self.max_spread = max_spread


class QuoteBuyer(Strategy):
    def __init__(self, config):
        super().__init__(config)
        self.quotes = 0

    def on_start(self):
        self.log.info("starting")
        self.subscribe_quotes(self.config.instrument_id)

    def on_quote(self, quote):
        self.quotes += 1
        spread = quote.ask_price - quote.bid_price
        self.log.info(f"quote {self.quotes} spread {spread}")
        if spread <= self.config.max_spread:
            order = self.order_factory.market(
                self.config.instrument_id, OrderSide.BUY, self.config.trade_size, tags=["narrow"])
            self.submit_order(order)
            self.log.info(f"submitted {order.client_order_id} {order.quantity}")

    def on_stop(self):
        self.unsubscribe_quotes(self.config.instrument_id)
        self.log.info(f"stopped after {self.quotes}")
