# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Strategies that fail, or act in ways the host must handle."""

import sys

import helper
from pumatrader.model import ExecAlgorithmId
from pumatrader.model import InstrumentId
from pumatrader.model import OrderSide
from pumatrader.model import Price
from pumatrader.model import Quantity
from pumatrader.model import TimeInForce
from pumatrader.trading import Strategy
from pumatrader.trading import StrategyConfig

BTC = InstrumentId.from_str("BTC-PERPETUAL.DERIBIT")


class Quiet(Strategy):
    """Overrides nothing."""


class Lifecycle(Strategy):
    """Logs each lifecycle hook with the state it runs in."""

    def __init__(self):
        self.before = (self.trader_id, self.state(), self.is_ready())

    def _ran(self, hook):
        self.log.info(f"{hook} {self.state()}")

    def on_start(self):
        self._ran("on_start")
        self.log.info(f"{self.before} {self.trader_id} {self.strategy_id}")

    def on_stop(self):
        self._ran("on_stop")

    def on_resume(self):
        self._ran("on_resume")

    def on_reset(self):
        self._ran("on_reset")

    def on_dispose(self):
        self._ran("on_dispose")

    def on_degrade(self):
        self._ran("on_degrade")

    def on_fault(self):
        self._ran("on_fault")


class Failing(Strategy):
    """Fails in ``on_quote``: the bid's whole part chooses how."""

    def on_start(self):
        self.subscribe_quotes(BTC)

    def on_quote(self, quote):
        kind = int(quote.bid_price)
        if kind == 1:
            raise ValueError("bad value \u20ac \U0001F600")
        if kind == 2:
            raise SystemExit(3)
        if kind == 3:
            sys.exit()
        if kind == 4:
            raise KeyboardInterrupt
        if kind == 5:
            try:
                raise KeyError("inner")
            except KeyError as e:
                raise ValueError("outer") from e
        if kind == 6:
            self.on_quote(quote)
        if kind == 7:
            raise ValueError("lone surrogate \ud800")
        if kind == 8:
            self.submit_order(self.order_factory.market(
                BTC, OrderSide.BUY, Quantity.from_int(1),
                exec_algorithm_id=ExecAlgorithmId("TWAP")))
        if kind == 9:
            try:
                self.submit_order(self.order_factory.market(
                    BTC, OrderSide.BUY, Quantity.from_int(1)))
            except Exception:
                self.log.error("must not be caught")
        self.log.info(f"fine {kind}")


class FailingStart(Strategy):
    def on_start(self):
        raise SystemExit("no start")


class FailingInit(Strategy):
    def __init__(self):
        raise SystemExit(4)


class Counter(Strategy):
    """Shows whether module state survives from an earlier load."""

    def on_start(self):
        helper.loads.append(1)
        self.log.info(f"helper {len(helper.loads)} order {list({'a', 'b', 'c', 'd', 'e'})}")


class FactoryProbe(Strategy):
    """Logs what its order factory is and makes."""

    def on_start(self):
        factory = self.order_factory
        for name in ("trader_id", "strategy_id"):
            try:
                setattr(factory, name, None)
            except AttributeError:
                self.log.info(f"{name} {getattr(factory, name)}")
        order = factory.market(BTC, OrderSide.BUY, Quantity.from_int(5))
        self.log.info(f"{type(order).__name__} {order.side!r} {order.quantity!r}")
        try:
            factory.market(BTC, OrderSide.BUY, Quantity.from_int(5),
                           time_in_force=TimeInForce.GTD)
        except ValueError as e:
            self.log.info(f"ValueError {e}")
        self.log.info(f"{order.client_order_id} {factory.generate_client_order_id()} "
                      f"{factory.get_client_order_id_count()} "
                      f"{factory.get_order_list_id_count()}")


class Stops(Lifecycle):
    """Stops itself on the first quote."""

    def __init__(self, config=None):
        super().__init__()

    def on_start(self):
        self.subscribe_quotes(BTC)

    def on_quote(self, quote):
        self.stop()
        self.log.info(f"after stop() {self.state()} {self.is_running()}")


class StopsInStart(Lifecycle):
    def on_start(self):
        self.stop()


class ManagedStop(StrategyConfig):
    def __new__(cls):
        return super().__new__(cls, manage_stop=True)


class UsesNumpy(Strategy):
    def on_start(self):
        import numpy as np
        prices = np.array([float(Price.from_str(text)) for text in ("1.5", "2.5", "5.0")])
        self.log.info(f"{prices.mean()} {np.linalg.norm(prices):.6f}")


class WantsBars(Strategy):
    def on_bar(self, bar):
        pass

    def on_order_filled(self, event):
        pass


class NotAStrategy:
    pass


class Configured(Strategy):
    def on_start(self):
        self.log.info(repr(self.config.values))


class AnyConfig:
    """A plain config: only its ID, tag and log settings reach the engine."""

    def __init__(self, **values):
        self.values = values
        self.order_id_tag = "007"
        self.log_commands = False


class PlainTag:
    def __init__(self, order_id_tag):
        self.order_id_tag = order_id_tag
