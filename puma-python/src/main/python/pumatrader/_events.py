# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/model/src/python/events/mod.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Order and position events, which ``pumatrader.model`` exports. They are immutable."""

from pumatrader._java import Constant
from pumatrader._java import Value
from pumatrader._java import class_name
from pumatrader._java import decimal_from_java
from pumatrader._java import listed
from pumatrader._java import text_map
from pumatrader._types import AccountId
from pumatrader._types import ClientOrderId
from pumatrader._types import ContingencyType
from pumatrader._types import Currency
from pumatrader._types import ExecAlgorithmId
from pumatrader._types import InstrumentId
from pumatrader._types import LiquiditySide
from pumatrader._types import Money
from pumatrader._types import OrderListId
from pumatrader._types import OrderSide
from pumatrader._types import OrderType
from pumatrader._types import PositionId
from pumatrader._types import PositionSide
from pumatrader._types import Price
from pumatrader._types import Quantity
from pumatrader._types import StrategyId
from pumatrader._types import TimeInForce
from pumatrader._types import TradeId
from pumatrader._types import TraderId
from pumatrader._types import TrailingOffsetType
from pumatrader._types import TriggerType
from pumatrader._types import VenueOrderId
from pumatrader.core import UUID4


class _Event(Value):
    """What order and position events share."""

    trader_id = Constant("traderId", TraderId.from_java)
    strategy_id = Constant("strategyId", StrategyId.from_java)
    instrument_id = Constant("instrumentId", InstrumentId.from_java)
    event_id = Constant("eventId", UUID4.from_java)
    ts_event = Constant("tsEvent")
    ts_init = Constant("tsInit")

    def __repr__(self):
        return str(self)


class OrderEvent(_Event):
    """The base of the order events."""

    client_order_id = Constant("clientOrderId", ClientOrderId.from_java)
    causation_id = Constant("causationId", UUID4.from_java)


class PositionEvent(_Event):
    """The base of the position events."""

    position_id = Constant("positionId", PositionId.from_java)
    account_id = Constant("accountId", AccountId.from_java)
    opening_order_id = Constant("openingOrderId", ClientOrderId.from_java)
    entry = Constant("entry", OrderSide.from_java)
    side = Constant("side", PositionSide.from_java)
    signed_qty = Constant("signedQty", decimal_from_java)
    quantity = Constant("quantity", Quantity.from_java)
    last_qty = Constant("lastQty", Quantity.from_java)
    last_px = Constant("lastPx", Price.from_java)
    currency = Constant("currency", Currency.from_java)
    avg_px_open = Constant("avgPxOpen", decimal_from_java)
    realized_pnl = Constant("realizedPnl", Money.from_java)


class OrderInitialized(OrderEvent):
    """The first event of an order, with all its terms."""

    order_side = Constant("orderSide", OrderSide.from_java)
    order_type = Constant("orderType", OrderType.from_java)
    quantity = Constant("quantity", Quantity.from_java)
    time_in_force = Constant("timeInForce", TimeInForce.from_java)
    post_only = Constant("postOnly")
    reduce_only = Constant("reduceOnly")
    quote_quantity = Constant("quoteQuantity")
    reconciliation = Constant("reconciliation")
    price = Constant("price", Price.from_java)
    activation_price = Constant("activationPrice", Price.from_java)
    trigger_price = Constant("triggerPrice", Price.from_java)
    trigger_type = Constant("triggerType", TriggerType.from_java)
    limit_offset = Constant("limitOffset", decimal_from_java)
    trailing_offset = Constant("trailingOffset", decimal_from_java)
    trailing_offset_type = Constant("trailingOffsetType", TrailingOffsetType.from_java)
    expire_time = Constant("expireTime")
    display_qty = Constant("displayQty", Quantity.from_java)
    emulation_trigger = Constant("emulationTrigger", TriggerType.from_java)
    trigger_instrument_id = Constant("triggerInstrumentId", InstrumentId.from_java)
    contingency_type = Constant("contingencyType", ContingencyType.from_java)
    order_list_id = Constant("orderListId", OrderListId.from_java)
    linked_order_ids = Constant("linkedOrderIds", listed(ClientOrderId.from_java))
    parent_order_id = Constant("parentOrderId", ClientOrderId.from_java)
    exec_algorithm_id = Constant("execAlgorithmId", ExecAlgorithmId.from_java)
    exec_algorithm_params = Constant("execAlgorithmParams", text_map)
    exec_spawn_id = Constant("execSpawnId", ClientOrderId.from_java)
    tags = Constant("tags", list)


class OrderDenied(OrderEvent):
    """The engine refused an order."""

    reason = Constant("reason")


class OrderEmulated(OrderEvent):
    """The engine holds an order until its trigger."""



class OrderReleased(OrderEvent):
    """The engine released an emulated order."""

    released_price = Constant("releasedPrice", Price.from_java)


class OrderSubmitted(OrderEvent):
    """An order was sent to the venue."""

    account_id = Constant("accountId", AccountId.from_java)


class OrderRejected(OrderEvent):
    """The venue refused an order."""

    account_id = Constant("accountId", AccountId.from_java)
    reason = Constant("reason")
    reconciliation = Constant("reconciliation")
    due_post_only = Constant("duePostOnly")


class OrderAccepted(OrderEvent):
    """The venue accepted an order."""

    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)
    reconciliation = Constant("reconciliation")


class OrderCanceled(OrderEvent):
    """An order was canceled."""

    reconciliation = Constant("reconciliation")
    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)
    reason = Constant("reason")


class OrderExpired(OrderEvent):
    """An order expired at the venue."""

    reconciliation = Constant("reconciliation")
    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)


class OrderTriggered(OrderEvent):
    """A stop order's trigger was reached."""

    reconciliation = Constant("reconciliation")
    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)


class OrderPendingUpdate(OrderEvent):
    """A change to an order was sent to the venue."""

    account_id = Constant("accountId", AccountId.from_java)
    reconciliation = Constant("reconciliation")
    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    quantity = Constant("quantity", Quantity.from_java)


class OrderPendingCancel(OrderEvent):
    """A cancel of an order was sent to the venue."""

    account_id = Constant("accountId", AccountId.from_java)
    reconciliation = Constant("reconciliation")
    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)


class OrderModifyDenied(OrderEvent):
    """The engine refused a change to an order."""

    reason = Constant("reason")
    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)


class OrderModifyRejected(OrderEvent):
    """The venue refused a change to an order."""

    reason = Constant("reason")
    reconciliation = Constant("reconciliation")
    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)


class OrderCancelDenied(OrderEvent):
    """The engine refused to cancel an order."""

    reason = Constant("reason")
    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)


class OrderCancelRejected(OrderEvent):
    """The venue refused to cancel an order."""

    reason = Constant("reason")
    reconciliation = Constant("reconciliation")
    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)


class OrderUpdated(OrderEvent):
    """An order's terms changed at the venue."""

    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)
    quantity = Constant("quantity", Quantity.from_java)
    price = Constant("price", Price.from_java)
    trigger_price = Constant("triggerPrice", Price.from_java)
    protection_price = Constant("protectionPrice", Price.from_java)
    is_quote_quantity = Constant("isQuoteQuantity")
    reconciliation = Constant("reconciliation")


class OrderFilled(OrderEvent):
    """An order was filled, in whole or in part."""

    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)
    trade_id = Constant("tradeId", TradeId.from_java)
    order_side = Constant("orderSide", OrderSide.from_java)
    order_type = Constant("orderType", OrderType.from_java)
    last_qty = Constant("lastQty", Quantity.from_java)
    last_px = Constant("lastPx", Price.from_java)
    currency = Constant("currency", Currency.from_java)
    liquidity_side = Constant("liquiditySide", LiquiditySide.from_java)
    reconciliation = Constant("reconciliation")
    position_id = Constant("positionId", PositionId.from_java)
    commission = Constant("commission", Money.from_java)
    info = Constant("info", text_map)
    is_buy = Constant("isBuy")
    is_sell = Constant("isSell")


class OrderFillVoided(OrderEvent):
    """The venue took back a fill."""

    venue_order_id = Constant("venueOrderId", VenueOrderId.from_java)
    account_id = Constant("accountId", AccountId.from_java)
    correction_id = Constant("correctionId")
    trade_id = Constant("tradeId", TradeId.from_java)
    voided_qty = Constant("voidedQty", Quantity.from_java)
    commission_voided = Constant("commissionVoided", Money.from_java)
    order_side = Constant("orderSide", OrderSide.from_java)
    order_type = Constant("orderType", OrderType.from_java)
    last_px = Constant("lastPx", Price.from_java)
    currency = Constant("currency", Currency.from_java)
    liquidity_side = Constant("liquiditySide", LiquiditySide.from_java)
    position_id = Constant("positionId", PositionId.from_java)
    reason = Constant("reason")
    info = Constant("info", text_map)
    reconciliation = Constant("reconciliation")
    is_reopened = Constant("isReopened")


class PositionOpened(PositionEvent):
    """A position was opened."""


class PositionChanged(PositionEvent):
    """A position grew or shrank."""

    peak_quantity = Constant("peakQuantity", Quantity.from_java)
    avg_px_close = Constant("avgPxClose", decimal_from_java)
    realized_return = Constant("realizedReturn")
    unrealized_pnl = Constant("unrealizedPnl", Money.from_java)
    ts_opened = Constant("tsOpened")


class PositionClosed(PositionEvent):
    """A position was closed."""

    closing_order_id = Constant("closingOrderId", ClientOrderId.from_java)
    peak_quantity = Constant("peakQuantity", Quantity.from_java)
    avg_px_close = Constant("avgPxClose", decimal_from_java)
    realized_return = Constant("realizedReturn")
    unrealized_pnl = Constant("unrealizedPnl", Money.from_java)
    duration = Constant("durationNs")
    ts_opened = Constant("tsOpened")
    ts_closed = Constant("tsClosed")


_CLASSES = {cls.__name__: cls for base in (OrderEvent, PositionEvent)
            for cls in base.__subclasses__()}


def event_from_java(java):
    """The wrapper of an order or position event, of the class of its kind."""
    return _CLASSES[class_name(java)].from_java(java)
