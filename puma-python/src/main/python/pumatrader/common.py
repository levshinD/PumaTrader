# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/common/src/python/order_factory.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""What strategies get from the engine: the logger, the order factory and component states."""

from pumatrader._java import Wrapper
from pumatrader._java import call
from pumatrader._java import check_type
from pumatrader._java import enum
from pumatrader._java import to_java
from pumatrader._java import to_java_or_none
from pumatrader.model import ClientOrderId
from pumatrader.model import ExecAlgorithmId
from pumatrader.model import InstrumentId
from pumatrader.model import MarketOrder
from pumatrader.model import OrderListId
from pumatrader.model import OrderSide
from pumatrader.model import Quantity
from pumatrader.model import StrategyId
from pumatrader.model import TimeInForce
from pumatrader.model import TraderId

ComponentState = enum("ComponentState", __name__, "io.pumatrader.common.component.ComponentState")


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


class OrderFactory(Wrapper):
    """Builds a strategy's orders, each with the next client order ID."""

    @property
    def trader_id(self):
        """The trader ID of the orders."""
        return TraderId.from_java(self._java.traderId())

    @property
    def strategy_id(self):
        """The strategy ID of the orders."""
        return StrategyId.from_java(self._java.strategyId())

    def get_client_order_id_count(self):
        """How many client order IDs were made."""
        return self._java.clientOrderIdCount()

    def get_order_list_id_count(self):
        """How many order list IDs were made."""
        return self._java.orderListIdCount()

    def generate_client_order_id(self):
        """The next client order ID."""
        return ClientOrderId.from_java(self._java.generateClientOrderId())

    def generate_order_list_id(self):
        """The next order list ID."""
        return OrderListId.from_java(self._java.generateOrderListId())

    def market(
        self,
        instrument_id,
        order_side,
        quantity,
        time_in_force=None,
        reduce_only=None,
        quote_quantity=None,
        exec_algorithm_id=None,
        exec_algorithm_params=None,
        tags=None,
        client_order_id=None,
    ):
        """A market order, good till canceled unless ``time_in_force`` says otherwise."""
        builder = self._java.market(
            to_java(instrument_id, InstrumentId), to_java(order_side, OrderSide),
            to_java(quantity, Quantity))
        if time_in_force is not None:
            builder.timeInForce(to_java(time_in_force, TimeInForce))
        if reduce_only is not None:
            builder.reduceOnly(check_type(reduce_only, bool))
        if quote_quantity is not None:
            builder.quoteQuantity(check_type(quote_quantity, bool))
        if exec_algorithm_id is not None:
            builder.execAlgorithmId(to_java(exec_algorithm_id, ExecAlgorithmId))
        if exec_algorithm_params is not None:
            builder.execAlgorithmParams({check_type(key, str): check_type(value, str)
                                         for key, value in exec_algorithm_params.items()})
        if tags is not None:
            if isinstance(tags, str):
                raise TypeError("tags must be a list of strings, not one string")
            builder.tags([check_type(tag, str) for tag in tags])
        builder.clientOrderId(to_java_or_none(client_order_id, ClientOrderId))
        return MarketOrder.from_java(call(builder.build))
