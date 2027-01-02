# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/model/src/python/{orders/mod,position}.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Orders and positions, which ``pumatrader.model`` exports. Make orders with the order factory."""

from pumatrader._events import event_from_java
from pumatrader._java import Constant
from pumatrader._java import Live
from pumatrader._java import Value
from pumatrader._java import Wrapper
from pumatrader._java import call
from pumatrader._java import decimal_from_java
from pumatrader._java import java_class
from pumatrader._java import listed
from pumatrader._java import text_map
from pumatrader._java import to_java
from pumatrader._java import unwrap
from pumatrader._types import AccountId
from pumatrader._types import ClientOrderId
from pumatrader._types import ContingencyType
from pumatrader._types import Currency
from pumatrader._types import ExecAlgorithmId
from pumatrader._types import InstrumentClass
from pumatrader._types import InstrumentId
from pumatrader._types import LiquiditySide
from pumatrader._types import Money
from pumatrader._types import OrderListId
from pumatrader._types import OrderSide
from pumatrader._types import OrderStatus
from pumatrader._types import OrderType
from pumatrader._types import PositionId
from pumatrader._types import PositionSide
from pumatrader._types import Price
from pumatrader._types import Quantity
from pumatrader._types import StrategyId
from pumatrader._types import Symbol
from pumatrader._types import TimeInForce
from pumatrader._types import TradeId
from pumatrader._types import TraderId
from pumatrader._types import TriggerType
from pumatrader._types import Venue
from pumatrader._types import VenueOrderId
from pumatrader.core import UUID4

_JOrder = java_class("io.pumatrader.model.orders.Order")


class Order(Wrapper):
    """A read-only, live view of an order: it shows every later event."""

    trader_id = Constant("traderId", TraderId.from_java)
    strategy_id = Constant("strategyId", StrategyId.from_java)
    instrument_id = Constant("instrumentId", InstrumentId.from_java)
    client_order_id = Constant("clientOrderId", ClientOrderId.from_java)
    side = Constant("orderSide", OrderSide.from_java)
    order_type = Constant("orderType", OrderType.from_java)
    time_in_force = Constant("timeInForce", TimeInForce.from_java)
    is_buy = Constant("isBuy")
    is_sell = Constant("isSell")
    is_reduce_only = Constant("isReduceOnly")
    init_id = Constant("initId", UUID4.from_java)
    init_event = Constant("initEvent", event_from_java)
    ts_init = Constant("tsInit")
    trigger_instrument_id = Constant("triggerInstrumentId", InstrumentId.from_java)
    contingency_type = Constant("contingencyType", ContingencyType.from_java)
    parent_order_id = Constant("parentOrderId", ClientOrderId.from_java)
    exec_algorithm_id = Constant("execAlgorithmId", ExecAlgorithmId.from_java)
    exec_algorithm_params = Constant("execAlgorithmParams", text_map)
    exec_spawn_id = Constant("execSpawnId", ClientOrderId.from_java)
    tags = Constant("tags", list)
    is_primary = Constant("isPrimary")
    is_spawned = Constant("isSpawned")

    status = Live("status", OrderStatus.from_java)
    quantity = Live("quantity", Quantity.from_java)
    filled_qty = Live("filledQty", Quantity.from_java)
    leaves_qty = Live("leavesQty", Quantity.from_java)
    overfill_qty = Live("overfillQty", Quantity.from_java)
    display_qty = Live("displayQty", Quantity.from_java)
    avg_px = Live("avgPx", decimal_from_java)
    slippage = Live("slippage", decimal_from_java)
    liquidity_side = Live("liquiditySide", LiquiditySide.from_java)
    venue_order_id = Live("venueOrderId", VenueOrderId.from_java)
    venue_order_ids = Live("venueOrderIds", listed(VenueOrderId.from_java))
    position_id = Live("positionId", PositionId.from_java)
    account_id = Live("accountId", AccountId.from_java)
    last_trade_id = Live("lastTradeId", TradeId.from_java)
    trade_ids = Live("tradeIds", listed(TradeId.from_java))
    emulation_trigger = Live("emulationTrigger", TriggerType.from_java)
    # Submitting a list of orders gives each order its list.
    order_list_id = Live("orderListId", OrderListId.from_java)
    linked_order_ids = Live("linkedOrderIds", listed(ClientOrderId.from_java))
    last_event = Live("lastEvent", event_from_java)
    event_count = Live("eventCount")
    ts_submitted = Live("tsSubmitted")
    ts_accepted = Live("tsAccepted")
    ts_closed = Live("tsClosed")
    ts_last = Live("tsLast")
    has_price = Live("hasPrice")
    is_quote_quantity = Live("isQuoteQuantity")
    is_passive = Live("isPassive")
    is_aggressive = Live("isAggressive")
    is_emulated = Live("isEmulated")
    is_active_local = Live("isActiveLocal")
    is_open = Live("isOpen")
    is_closed = Live("isClosed")
    is_canceled = Live("isCanceled")
    is_inflight = Live("isInflight")
    is_pending_update = Live("isPendingUpdate")
    is_pending_cancel = Live("isPendingCancel")

    @property
    def has_trigger_price(self):
        """Whether the order has a trigger price."""
        return self._java.triggerPrice() is not None

    def events(self):
        """The order's events, oldest first."""
        return [event_from_java(event) for event in self._java.events()]

    def commission(self, currency):
        """The commission paid in a currency, or None."""
        money = self._java.commission(to_java(currency, Currency))
        return None if money is None else Money.from_java(money)

    def commissions(self):
        """The commissions paid, by currency."""
        return {Currency.from_java(currency): Money.from_java(money)
                for currency, money in self._java.commissions().items()}

    def signed_decimal_qty(self):
        """The quantity as a number, negative for a sell."""
        return decimal_from_java(self._java.signedDecimalQty())

    def would_reduce_only(self, side, position_qty):
        """Whether the order would only reduce a position of this side and quantity."""
        return self._java.wouldReduceOnly(to_java(side, PositionSide),
                                          to_java(position_qty, Quantity))

    @staticmethod
    def opposite_side(side):
        """The other side."""
        return OrderSide.from_java(_JOrder.oppositeSide(to_java(side, OrderSide)))

    @staticmethod
    def closing_side(side):
        """The side of an order that closes a position, or None for a flat one."""
        closing = _JOrder.closingSide(to_java(side, PositionSide))
        return None if closing is None else OrderSide.from_java(closing)

    def __eq__(self, other):
        if type(other) is not type(self):
            return NotImplemented
        return self.client_order_id == other.client_order_id

    def __hash__(self):
        return hash(self.client_order_id)

    def __repr__(self):
        return str(self)


class MarketOrder(Order):
    """An order to trade at once at the best price."""


class LimitOrder(Order):
    """An order to trade at its price or better."""

    is_post_only = Constant("isPostOnly")
    expire_time = Live("expireTime")
    price = Live("price", Price.from_java)


class StopMarketOrder(Order):
    """An order that becomes a market order at its trigger price."""

    trigger_type = Constant("triggerType", TriggerType.from_java)
    expire_time = Live("expireTime")
    trigger_price = Live("triggerPrice", Price.from_java)
    is_triggered = Live("isTriggered")


class StopLimitOrder(Order):
    """An order that becomes a limit order at its trigger price."""

    is_post_only = Constant("isPostOnly")
    trigger_type = Constant("triggerType", TriggerType.from_java)
    expire_time = Live("expireTime")
    price = Live("price", Price.from_java)
    trigger_price = Live("triggerPrice", Price.from_java)
    is_triggered = Live("isTriggered")


_CLASSES = {
    "MARKET": MarketOrder,
    "LIMIT": LimitOrder,
    "STOP_MARKET": StopMarketOrder,
    "STOP_LIMIT": StopLimitOrder,
}


def order_from_java(java):
    """The wrapper of an order, of the class of its type."""
    return _CLASSES[java.orderType().name()].from_java(java)


class OrderList(Value):
    """Orders that were submitted together."""

    id = Constant("id", OrderListId.from_java)
    instrument_id = Constant("instrumentId", InstrumentId.from_java)
    strategy_id = Constant("strategyId", StrategyId.from_java)
    first_client_order_id = Constant("first", unwrap(ClientOrderId.from_java))
    ts_init = Constant("tsInit")

    def client_order_ids(self):
        """The IDs of the orders."""
        return [ClientOrderId.from_java(item) for item in self._java.clientOrderIds()]

    def __len__(self):
        return self._java.size()

    def __repr__(self):
        return str(self)


class Position(Wrapper):
    """A read-only, live view of a position: it shows every later fill."""

    id = Constant("id", PositionId.from_java)
    trader_id = Constant("traderId", TraderId.from_java)
    strategy_id = Constant("strategyId", StrategyId.from_java)
    instrument_id = Constant("instrumentId", InstrumentId.from_java)
    account_id = Constant("accountId", AccountId.from_java)
    symbol = Constant("symbol", Symbol.from_java)
    venue = Constant("venue", Venue.from_java)
    price_precision = Constant("pricePrecision")
    size_precision = Constant("sizePrecision")
    multiplier = Constant("multiplier", Quantity.from_java)
    is_inverse = Constant("isInverse")
    instrument_class = Constant("instrumentClass", InstrumentClass.from_java)
    base_currency = Constant("baseCurrency", Currency.from_java)
    quote_currency = Constant("quoteCurrency", Currency.from_java)
    settlement_currency = Constant("settlementCurrency", Currency.from_java)

    # A position that is opened again after a close gets new ones.
    opening_order_id = Live("openingOrderId", ClientOrderId.from_java)
    closing_order_id = Live("closingOrderId", ClientOrderId.from_java)
    entry = Live("entry", OrderSide.from_java)
    side = Live("side", PositionSide.from_java)
    signed_qty = Live("signedQty", decimal_from_java)
    quantity = Live("quantity", Quantity.from_java)
    peak_qty = Live("peakQty", Quantity.from_java)
    avg_px_open = Live("avgPxOpen", decimal_from_java)
    avg_px_close = Live("avgPxClose", decimal_from_java)
    realized_return = Live("realizedReturn")
    realized_pnl = Live("realizedPnl", Money.from_java)
    last_event = Live("lastEvent", event_from_java)
    last_trade_id = Live("lastTradeId", TradeId.from_java)
    event_count = Live("eventCount")
    is_open = Live("isOpen")
    is_closed = Live("isClosed")
    is_long = Live("isLong")
    is_short = Live("isShort")
    ts_init = Live("tsInit")
    ts_opened = Live("tsOpened")
    ts_last = Live("tsLast")
    ts_closed = Live("tsClosed")
    duration_ns = Live("durationNs")

    def events(self):
        """The fills, oldest first."""
        return [event_from_java(event) for event in self._java.events()]

    def client_order_ids(self):
        """The IDs of the orders that were filled, sorted."""
        return [ClientOrderId.from_java(item) for item in self._java.clientOrderIds()]

    def venue_order_ids(self):
        """The venue's IDs of the orders that were filled, sorted."""
        return [VenueOrderId.from_java(item) for item in self._java.venueOrderIds()]

    def trade_ids(self):
        """The IDs of the trades, sorted."""
        return [TradeId.from_java(item) for item in self._java.tradeIds()]

    def commissions(self):
        """The commissions paid, one amount for each currency."""
        return [Money.from_java(item) for item in self._java.commissions()]

    def unrealized_pnl(self, last):
        """The profit of closing the open quantity at a price."""
        return Money.from_java(call(self._java.unrealizedPnl, to_java(last, Price)))

    def total_pnl(self, last):
        """The realized profit and the unrealized profit at a price."""
        return Money.from_java(call(self._java.totalPnl, to_java(last, Price)))

    def notional_value(self, price):
        """The value of the open quantity at a price."""
        return Money.from_java(call(self._java.notionalValue, to_java(price, Price)))

    def is_opposite_side(self, side):
        """Whether an order of this side reduces the position."""
        return self._java.isOppositeSide(to_java(side, OrderSide))

    def __eq__(self, other):
        if type(other) is not type(self):
            return NotImplemented
        return self.id == other.id

    def __hash__(self):
        return hash(self.id)

    def __repr__(self):
        return str(self)
