# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The order factory. Follows upstream's ``test_order_factory.py``."""

from jep import findClass

from pumatrader.common import OrderFactory
from pumatrader.model import ClientOrderId
from pumatrader.model import ContingencyType
from pumatrader.model import ExecAlgorithmId
from pumatrader.model import InstrumentId
from pumatrader.model import OrderListId
from pumatrader.model import OrderSide
from pumatrader.model import OrderType
from pumatrader.model import Price
from pumatrader.model import Quantity
from pumatrader.model import StrategyId
from pumatrader.model import TimeInForce
from pumatrader.model import TraderId
from pumatrader.model import TriggerType

INSTRUMENT_ID = InstrumentId.from_str("BTCUSDT.BINANCE")
TRIGGER_INSTRUMENT_ID = InstrumentId.from_str("ETHUSDT.BINANCE")
QUANTITY = Quantity.from_int(100)
DISPLAY_QTY = Quantity.from_int(50)
EXPIRE_TIME = 1_700_000_000_000_000_000
COMMON = {
    "time_in_force": TimeInForce.GTD,
    "expire_time": EXPIRE_TIME,
    "reduce_only": True,
    "quote_quantity": False,
    "display_qty": DISPLAY_QTY,
    "emulation_trigger": TriggerType.LAST_PRICE,
    "trigger_instrument_id": TRIGGER_INSTRUMENT_ID,
    "exec_algorithm_id": ExecAlgorithmId("VWAP"),
    "exec_algorithm_params": {"speed": "fast"},
}


def factory():
    java = findClass("io.pumatrader.common.factories.OrderFactory")
    uuids = findClass("io.pumatrader.core.UuidSource").seeded(1)
    clock = findClass("io.pumatrader.core.time.TestClock")(0)
    return OrderFactory.from_java(
        java(TraderId("TRADER-001")._java, StrategyId("S-001")._java, clock, uuids, False, True))


def raises(error, function, *args, **kwargs):
    try:
        function(*args, **kwargs)
    except error as e:
        assert type(e).__module__ == "builtins", type(e)
        return str(e)
    raise AssertionError(f"{error.__name__} was not raised")


def check_base(order, order_type, side, client_order_id, tags):
    assert order.order_type == order_type
    assert order.side == side
    assert order.client_order_id == ClientOrderId(client_order_id)
    assert order.instrument_id == INSTRUMENT_ID
    assert order.quantity == QUANTITY
    assert order.tags == tags
    assert order.time_in_force == TimeInForce.GTD
    assert order.expire_time == EXPIRE_TIME
    assert order.is_reduce_only is True
    assert order.is_quote_quantity is False
    assert order.display_qty == DISPLAY_QTY
    assert order.emulation_trigger == TriggerType.LAST_PRICE
    assert order.trigger_instrument_id == TRIGGER_INSTRUMENT_ID
    assert order.exec_algorithm_id == ExecAlgorithmId("VWAP")
    assert order.exec_algorithm_params == {"speed": "fast"}


def test_order_factory_exposes_read_only_identity():
    made = factory()
    assert made.trader_id == TraderId("TRADER-001")
    assert made.strategy_id == StrategyId("S-001")
    raises(AttributeError, setattr, made, "trader_id", TraderId("TRADER-999"))
    raises(AttributeError, setattr, made, "strategy_id", StrategyId("S-999"))


def test_order_factory_generates_and_resets_ids():
    made = factory()
    assert made.generate_client_order_id() == ClientOrderId("O-19700101-000000-001-001-1")
    assert made.generate_order_list_id() == OrderListId("OL-19700101-000000-001-001-1")
    assert made.get_client_order_id_count() == 1
    assert made.get_order_list_id_count() == 1
    made.reset()
    assert made.get_client_order_id_count() == 0
    assert made.get_order_list_id_count() == 0


def test_order_factory_does_not_expose_internal_count_setters():
    assert not hasattr(factory(), "set_client_order_id_count")
    assert not hasattr(factory(), "set_order_list_id_count")


def test_market_forwards_every_parameter():
    order = factory().market(
        INSTRUMENT_ID, OrderSide.BUY, QUANTITY, time_in_force=TimeInForce.FOK, reduce_only=True,
        quote_quantity=True, exec_algorithm_id=ExecAlgorithmId("VWAP"),
        exec_algorithm_params={"speed": "fast"}, tags=["market", "factory"],
        client_order_id=ClientOrderId("O-MARKET"))
    assert order.order_type == OrderType.MARKET
    assert order.time_in_force == TimeInForce.FOK
    assert order.is_reduce_only is True
    assert order.is_quote_quantity is True
    assert order.exec_algorithm_id == ExecAlgorithmId("VWAP")
    assert order.exec_algorithm_params == {"speed": "fast"}
    assert order.tags == ["market", "factory"]
    assert order.client_order_id == ClientOrderId("O-MARKET")


def test_limit_forwards_every_parameter():
    order = factory().limit(
        INSTRUMENT_ID, OrderSide.BUY, QUANTITY, Price.from_str("50000.00"), post_only=True,
        tags=["limit"], client_order_id=ClientOrderId("O-LIMIT"), **COMMON)
    check_base(order, OrderType.LIMIT, OrderSide.BUY, "O-LIMIT", ["limit"])
    assert order.price == Price.from_str("50000.00")
    assert order.is_post_only is True


def test_stop_market_forwards_every_parameter():
    order = factory().stop_market(
        INSTRUMENT_ID, OrderSide.SELL, QUANTITY, Price.from_str("45000.00"),
        trigger_type=TriggerType.LAST_PRICE, tags=["stop"],
        client_order_id=ClientOrderId("O-STOP"), **COMMON)
    check_base(order, OrderType.STOP_MARKET, OrderSide.SELL, "O-STOP", ["stop"])
    assert order.trigger_price == Price.from_str("45000.00")
    assert order.trigger_type == TriggerType.LAST_PRICE


def test_stop_limit_forwards_every_parameter():
    order = factory().stop_limit(
        INSTRUMENT_ID, OrderSide.SELL, QUANTITY, Price.from_str("44900.00"),
        Price.from_str("45000.00"), trigger_type=TriggerType.LAST_PRICE, post_only=True,
        tags=["stop"], client_order_id=ClientOrderId("O-STOP"), **COMMON)
    check_base(order, OrderType.STOP_LIMIT, OrderSide.SELL, "O-STOP", ["stop"])
    assert order.price == Price.from_str("44900.00")
    assert order.trigger_price == Price.from_str("45000.00")
    assert order.trigger_type == TriggerType.LAST_PRICE
    assert order.is_post_only is True


def test_bracket_links_its_legs():
    made = factory()
    entry, stop, profit = made.bracket(
        INSTRUMENT_ID, OrderSide.BUY, QUANTITY, tp_price=Price.from_str("51000.00"),
        sl_trigger_price=Price.from_str("49000.00"), entry_tags=["entry"], sl_tags=["sl"],
        tp_tags=["tp"])
    assert [o.order_type for o in (entry, stop, profit)] == [
        OrderType.MARKET, OrderType.STOP_MARKET, OrderType.LIMIT]
    assert [o.side for o in (entry, stop, profit)] == [
        OrderSide.BUY, OrderSide.SELL, OrderSide.SELL]
    assert [o.tags for o in (entry, stop, profit)] == [["entry"], ["sl"], ["tp"]]
    assert entry.contingency_type == ContingencyType.OTO
    assert stop.contingency_type == ContingencyType.OUO
    assert entry.linked_order_ids == [stop.client_order_id, profit.client_order_id]
    assert stop.linked_order_ids == [profit.client_order_id]
    assert stop.parent_order_id == entry.client_order_id
    assert {o.order_list_id for o in (entry, stop, profit)} == {
        OrderListId("OL-19700101-000000-001-001-1")}
    assert stop.trigger_price == Price.from_str("49000.00")
    assert profit.price == Price.from_str("51000.00")


def test_bracket_accepts_legacy_positional_arguments():
    entry, stop, profit = factory().bracket(
        INSTRUMENT_ID, OrderSide.BUY, QUANTITY, False, TriggerType.LAST_PRICE,
        TRIGGER_INSTRUMENT_ID, ContingencyType.OCO, OrderType.STOP_LIMIT,
        Price.from_str("50100.00"), Price.from_str("50000.00"), EXPIRE_TIME, TimeInForce.GTD,
        True, ExecAlgorithmId("VWAP"), {"speed": "fast"}, ["entry"], ClientOrderId("O-ENTRY"),
        OrderType.LIMIT, Price.from_str("55000.00"),
        sl_trigger_price=Price.from_str("45000.00"))
    assert stop.trigger_price == Price.from_str("45000.00")
    assert entry.order_type == OrderType.STOP_LIMIT
    assert entry.price == Price.from_str("50100.00")
    assert entry.trigger_price == Price.from_str("50000.00")
    assert entry.expire_time == EXPIRE_TIME
    assert entry.is_post_only is True
    assert entry.emulation_trigger == TriggerType.LAST_PRICE
    assert entry.trigger_instrument_id == TRIGGER_INSTRUMENT_ID
    assert entry.exec_algorithm_params == {"speed": "fast"}
    assert entry.client_order_id == ClientOrderId("O-ENTRY")
    assert profit.price == Price.from_str("55000.00")
    assert stop.contingency_type == ContingencyType.OCO


def test_bracket_exits_are_reduce_only_unless_told_otherwise():
    prices = {"tp_price": Price.from_str("51000.00"), "sl_trigger_price": Price.from_str("49000.00")}
    for arguments, expected in (({}, [False, True, True]),
                                ({"tp_reduce_only": False}, [False, True, False]),
                                ({"sl_reduce_only": False}, [False, False, True])):
        orders = factory().bracket(INSTRUMENT_ID, OrderSide.BUY, QUANTITY, **prices, **arguments)
        assert [order.is_reduce_only for order in orders] == expected, arguments


def test_bracket_requires_its_prices():
    message = raises(ValueError, factory().bracket, INSTRUMENT_ID, OrderSide.BUY, QUANTITY,
                     sl_trigger_price=Price.from_str("45000.00"))
    assert "`tp_price` is required for a LIMIT take-profit" in message


def test_wrong_arguments_are_refused():
    made = factory()
    raises(TypeError, made.market, "BTCUSDT.BINANCE", OrderSide.BUY, QUANTITY)
    raises(TypeError, made.market, INSTRUMENT_ID, "BUY", QUANTITY)
    raises(TypeError, made.market, INSTRUMENT_ID, OrderSide.BUY, 100)
    raises(TypeError, made.market, INSTRUMENT_ID, OrderSide.BUY, QUANTITY, tags="text")
    raises(TypeError, made.limit, INSTRUMENT_ID, OrderSide.BUY, QUANTITY, 50000.0)
    raises(OverflowError, made.limit, INSTRUMENT_ID, OrderSide.BUY, QUANTITY,
           Price.from_str("1.0"), expire_time=-1)
    raises(ValueError, made.limit, INSTRUMENT_ID, OrderSide.BUY, QUANTITY, Price.from_str("1.0"),
           time_in_force=TimeInForce.GTD)


def test_missing_order_types_say_so():
    for name in ("market_to_limit", "market_if_touched", "limit_if_touched",
                 "trailing_stop_market", "trailing_stop_limit"):
        assert "is not supported yet" in raises(NotImplementedError, getattr(factory(), name))
