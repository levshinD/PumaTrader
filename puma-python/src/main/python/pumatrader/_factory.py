# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/common/src/python/order_factory.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The order factory, which ``pumatrader.common`` exports."""

from pumatrader._java import Constant
from pumatrader._java import Wrapper
from pumatrader._java import call
from pumatrader._java import check_type
from pumatrader._java import to_java
from pumatrader._java import to_java_or_none
from pumatrader._java import to_unsigned
from pumatrader._orders import LimitOrder
from pumatrader._orders import MarketOrder
from pumatrader._orders import StopLimitOrder
from pumatrader._orders import StopMarketOrder
from pumatrader._orders import order_from_java
from pumatrader._types import ClientOrderId
from pumatrader._types import ContingencyType
from pumatrader._types import ExecAlgorithmId
from pumatrader._types import InstrumentId
from pumatrader._types import OrderListId
from pumatrader._types import OrderSide
from pumatrader._types import OrderType
from pumatrader._types import Price
from pumatrader._types import Quantity
from pumatrader._types import StrategyId
from pumatrader._types import TimeInForce
from pumatrader._types import TraderId
from pumatrader._types import TrailingOffsetType
from pumatrader._types import TriggerType
from pumatrader._unsupported import unsupported


@unsupported(
    {
        "trailing, touched or market-to-limit orders": (
            "market_to_limit", "market_if_touched", "limit_if_touched", "trailing_stop_market",
            "trailing_stop_limit"),
    })
class OrderFactory(Wrapper):
    """Builds a strategy's orders, each with the next client order ID."""

    trader_id = Constant("traderId", TraderId.from_java)
    strategy_id = Constant("strategyId", StrategyId.from_java)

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

    def reset(self):
        """Starts the order and order list IDs from one again."""
        self._java.reset()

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
        builder = call(
            self._java.market, to_java(instrument_id, InstrumentId), to_java(order_side, OrderSide),
            to_java(quantity, Quantity))
        _set(builder, {
            "timeInForce": to_java_or_none(time_in_force, TimeInForce),
            "reduceOnly": _flag(reduce_only),
            "quoteQuantity": _flag(quote_quantity),
            "execAlgorithmId": to_java_or_none(exec_algorithm_id, ExecAlgorithmId),
            "execAlgorithmParams": _strings(exec_algorithm_params),
            "tags": _tags(tags),
            "clientOrderId": to_java_or_none(client_order_id, ClientOrderId),
        })
        return MarketOrder.from_java(call(builder.build))

    def limit(
        self,
        instrument_id,
        order_side,
        quantity,
        price,
        time_in_force=None,
        expire_time=None,
        post_only=None,
        reduce_only=None,
        quote_quantity=None,
        display_qty=None,
        emulation_trigger=None,
        trigger_instrument_id=None,
        exec_algorithm_id=None,
        exec_algorithm_params=None,
        tags=None,
        client_order_id=None,
    ):
        """An order to trade at ``price`` or better. ``expire_time`` is nanoseconds since 1970."""
        builder = call(
            self._java.limit, to_java(instrument_id, InstrumentId), to_java(order_side, OrderSide),
            to_java(quantity, Quantity), to_java(price, Price))
        _set(builder, {
            "timeInForce": to_java_or_none(time_in_force, TimeInForce),
            "expireTime": _time(expire_time),
            "postOnly": _flag(post_only),
            "reduceOnly": _flag(reduce_only),
            "quoteQuantity": _flag(quote_quantity),
            "displayQty": to_java_or_none(display_qty, Quantity),
            "emulationTrigger": to_java_or_none(emulation_trigger, TriggerType),
            "triggerInstrumentId": to_java_or_none(trigger_instrument_id, InstrumentId),
            "execAlgorithmId": to_java_or_none(exec_algorithm_id, ExecAlgorithmId),
            "execAlgorithmParams": _strings(exec_algorithm_params),
            "tags": _tags(tags),
            "clientOrderId": to_java_or_none(client_order_id, ClientOrderId),
        })
        return LimitOrder.from_java(call(builder.build))

    def stop_market(
        self,
        instrument_id,
        order_side,
        quantity,
        trigger_price,
        trigger_type=None,
        time_in_force=None,
        expire_time=None,
        reduce_only=None,
        quote_quantity=None,
        display_qty=None,
        emulation_trigger=None,
        trigger_instrument_id=None,
        exec_algorithm_id=None,
        exec_algorithm_params=None,
        tags=None,
        client_order_id=None,
    ):
        """An order that becomes a market order at ``trigger_price``."""
        builder = call(
            self._java.stopMarket, to_java(instrument_id, InstrumentId),
            to_java(order_side, OrderSide),
            to_java(quantity, Quantity), to_java(trigger_price, Price))
        _set(builder, {
            "triggerType": to_java_or_none(trigger_type, TriggerType),
            "timeInForce": to_java_or_none(time_in_force, TimeInForce),
            "expireTime": _time(expire_time),
            "reduceOnly": _flag(reduce_only),
            "quoteQuantity": _flag(quote_quantity),
            "displayQty": to_java_or_none(display_qty, Quantity),
            "emulationTrigger": to_java_or_none(emulation_trigger, TriggerType),
            "triggerInstrumentId": to_java_or_none(trigger_instrument_id, InstrumentId),
            "execAlgorithmId": to_java_or_none(exec_algorithm_id, ExecAlgorithmId),
            "execAlgorithmParams": _strings(exec_algorithm_params),
            "tags": _tags(tags),
            "clientOrderId": to_java_or_none(client_order_id, ClientOrderId),
        })
        return StopMarketOrder.from_java(call(builder.build))

    def stop_limit(
        self,
        instrument_id,
        order_side,
        quantity,
        price,
        trigger_price,
        trigger_type=None,
        time_in_force=None,
        expire_time=None,
        post_only=None,
        reduce_only=None,
        quote_quantity=None,
        display_qty=None,
        emulation_trigger=None,
        trigger_instrument_id=None,
        exec_algorithm_id=None,
        exec_algorithm_params=None,
        tags=None,
        client_order_id=None,
    ):
        """An order that becomes a limit order at ``trigger_price``."""
        builder = call(
            self._java.stopLimit, to_java(instrument_id, InstrumentId),
            to_java(order_side, OrderSide),
            to_java(quantity, Quantity),
            to_java(price, Price), to_java(trigger_price, Price))
        _set(builder, {
            "triggerType": to_java_or_none(trigger_type, TriggerType),
            "timeInForce": to_java_or_none(time_in_force, TimeInForce),
            "expireTime": _time(expire_time),
            "postOnly": _flag(post_only),
            "reduceOnly": _flag(reduce_only),
            "quoteQuantity": _flag(quote_quantity),
            "displayQty": to_java_or_none(display_qty, Quantity),
            "emulationTrigger": to_java_or_none(emulation_trigger, TriggerType),
            "triggerInstrumentId": to_java_or_none(trigger_instrument_id, InstrumentId),
            "execAlgorithmId": to_java_or_none(exec_algorithm_id, ExecAlgorithmId),
            "execAlgorithmParams": _strings(exec_algorithm_params),
            "tags": _tags(tags),
            "clientOrderId": to_java_or_none(client_order_id, ClientOrderId),
        })
        return StopLimitOrder.from_java(call(builder.build))

    def bracket(
        self,
        instrument_id,
        order_side,
        quantity,
        quote_quantity=False,
        emulation_trigger=None,
        trigger_instrument_id=None,
        contingency_type=ContingencyType.OUO,
        entry_order_type=OrderType.MARKET,
        entry_price=None,
        entry_trigger_price=None,
        expire_time=None,
        time_in_force=TimeInForce.GTC,
        entry_post_only=False,
        entry_exec_algorithm_id=None,
        entry_exec_algorithm_params=None,
        entry_tags=None,
        entry_client_order_id=None,
        tp_order_type=OrderType.LIMIT,
        tp_price=None,
        tp_trigger_price=None,
        tp_trigger_type=TriggerType.DEFAULT,
        tp_activation_price=None,
        tp_trailing_offset=None,
        tp_trailing_offset_type=TrailingOffsetType.PRICE,
        tp_limit_offset=None,
        tp_time_in_force=TimeInForce.GTC,
        tp_post_only=True,
        tp_exec_algorithm_id=None,
        tp_exec_algorithm_params=None,
        tp_tags=None,
        tp_client_order_id=None,
        sl_order_type=OrderType.STOP_MARKET,
        sl_trigger_price=None,
        sl_trigger_type=TriggerType.DEFAULT,
        sl_activation_price=None,
        sl_trailing_offset=None,
        sl_trailing_offset_type=TrailingOffsetType.PRICE,
        sl_time_in_force=TimeInForce.GTC,
        sl_exec_algorithm_id=None,
        sl_exec_algorithm_params=None,
        sl_tags=None,
        sl_client_order_id=None,
        tp_reduce_only=True,
        sl_reduce_only=True,
    ):
        """An entry order with a stop-loss and a take-profit, as a list in that order.

        The take-profit must be a limit order and the stop-loss a stop-market order. The arguments
        for a trailing or touched order are refused, because the engine has no such orders yet.
        """
        _refuse({
            "tp_trigger_price": tp_trigger_price is not None,
            "tp_trigger_type": tp_trigger_type is not TriggerType.DEFAULT,
            "tp_activation_price": tp_activation_price is not None,
            "tp_trailing_offset": tp_trailing_offset is not None,
            "tp_trailing_offset_type": tp_trailing_offset_type is not TrailingOffsetType.PRICE,
            "tp_limit_offset": tp_limit_offset is not None,
            "sl_activation_price": sl_activation_price is not None,
            "sl_trailing_offset": sl_trailing_offset is not None,
            "sl_trailing_offset_type": sl_trailing_offset_type is not TrailingOffsetType.PRICE,
        })
        builder = call(
            self._java.bracket, to_java(instrument_id, InstrumentId),
            to_java(order_side, OrderSide), to_java(quantity, Quantity))
        _set(builder, {
            "quoteQuantity": _flag(quote_quantity),
            "emulationTrigger": to_java_or_none(emulation_trigger, TriggerType),
            "triggerInstrumentId": to_java_or_none(trigger_instrument_id, InstrumentId),
            "contingencyType": to_java(contingency_type, ContingencyType),
            "entryOrderType": to_java(entry_order_type, OrderType),
            "entryPrice": to_java_or_none(entry_price, Price),
            "entryTriggerPrice": to_java_or_none(entry_trigger_price, Price),
            "expireTime": _time(expire_time),
            "timeInForce": to_java(time_in_force, TimeInForce),
            "entryPostOnly": _flag(entry_post_only),
            "entryExecAlgorithmId": to_java_or_none(entry_exec_algorithm_id, ExecAlgorithmId),
            "entryExecAlgorithmParams": _strings(entry_exec_algorithm_params),
            "entryTags": _tags(entry_tags),
            "entryClientOrderId": to_java_or_none(entry_client_order_id, ClientOrderId),
            "tpOrderType": to_java(tp_order_type, OrderType),
            "tpPrice": to_java_or_none(tp_price, Price),
            "tpTimeInForce": to_java(tp_time_in_force, TimeInForce),
            "tpPostOnly": _flag(tp_post_only),
            "tpReduceOnly": _flag(tp_reduce_only),
            "tpExecAlgorithmId": to_java_or_none(tp_exec_algorithm_id, ExecAlgorithmId),
            "tpExecAlgorithmParams": _strings(tp_exec_algorithm_params),
            "tpTags": _tags(tp_tags),
            "tpClientOrderId": to_java_or_none(tp_client_order_id, ClientOrderId),
            "slOrderType": to_java(sl_order_type, OrderType),
            "slTriggerPrice": to_java_or_none(sl_trigger_price, Price),
            "slTriggerType": to_java(sl_trigger_type, TriggerType),
            "slTimeInForce": to_java(sl_time_in_force, TimeInForce),
            "slReduceOnly": _flag(sl_reduce_only),
            "slExecAlgorithmId": to_java_or_none(sl_exec_algorithm_id, ExecAlgorithmId),
            "slExecAlgorithmParams": _strings(sl_exec_algorithm_params),
            "slTags": _tags(sl_tags),
            "slClientOrderId": to_java_or_none(sl_client_order_id, ClientOrderId),
        })
        return [order_from_java(order) for order in call(builder.build)]


def _set(builder, values):
    """Sets the values that are not None. The builder's own defaults stand for the others."""
    for name, value in values.items():
        if value is not None:
            call(getattr(builder, name), value)


def _flag(value):
    return None if value is None else check_type(value, bool)


def _time(value):
    return None if value is None else to_unsigned(value, 63)


def _strings(values):
    return None if values is None else {
        check_type(key, str): check_type(value, str) for key, value in values.items()}


def _tags(tags):
    if isinstance(tags, str):
        raise TypeError("tags must be a list of strings, not one string")
    return None if tags is None else [check_type(tag, str) for tag in tags]


def _refuse(given):
    names = [name for name, is_given in given.items() if is_given]
    if names:
        raise NotImplementedError(
            "The engine has no trailing or touched orders yet: " + ", ".join(names))
