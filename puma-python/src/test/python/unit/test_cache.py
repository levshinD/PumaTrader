# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The read-only cache, filled by ``CacheStub`` in Java."""

import inspect

from jep import findClass

from pumatrader.common import Cache
from pumatrader.model import AggregationSource
from pumatrader.model import BarType
from pumatrader.model import ClientOrderId
from pumatrader.model import InstrumentId
from pumatrader.model import OrderSide
from pumatrader.model import PositionId
from pumatrader.model import Price
from pumatrader.model import PriceType
from pumatrader.model import StrategyId
from pumatrader.model import Venue
from pumatrader.model import VenueOrderId

BTC = InstrumentId.from_str("BTC-PERPETUAL.DERIBIT")
ETH = InstrumentId.from_str("ETH-PERPETUAL.DERIBIT")
BARS = BarType.from_str(f"{BTC}-1-MINUTE-LAST-EXTERNAL")
OPEN = ClientOrderId("O-OPEN")
FILLED = ClientOrderId("O-FILLED")
NONE = ClientOrderId("O-NONE")
CACHE = Cache.from_java(findClass("io.pumatrader.python.CacheStub").filled())
EMPTY = Cache.from_java(findClass("io.pumatrader.python.CacheStub").empty())


def test_market_data_is_newest_first():
    c = CACHE
    for one, many, count, has, key in (
            (c.quote, c.quotes, c.quote_count, c.has_quotes, BTC),
            (c.trade, c.trades, c.trade_count, c.has_trades, BTC),
            (c.bar, c.bars, c.bar_count, c.has_bars, BARS),
            (c.mark_price, c.mark_prices, c.mark_price_count, c.has_mark_prices, BTC),
            (c.index_price, c.index_prices, c.index_price_count, c.has_index_prices, BTC),
            (c.funding_rate, c.funding_rates, c.funding_rate_count, c.has_funding_rates, BTC)):
        name = one.__name__
        assert count(key) == 2, name
        assert has(key) is True, name
        assert [item.ts_event for item in many(key)] == [2, 1], name
        assert one(key) == many(key)[0], name
        assert one(key, 1) == many(key)[1], name
        assert one(key, 2) is None, name


def test_an_empty_cache_has_nothing():
    c = EMPTY
    assert (c.quote(BTC), c.trade(BTC), c.bar(BARS), c.order(OPEN), c.instrument(BTC)) == (
        None, None, None, None, None)
    assert not c.quotes(BTC)
    assert (c.quote_count(BTC), c.has_quotes(BTC)) == (0, False)
    assert (c.orders(), c.positions(), c.instruments(), c.order_lists()) == ([], [], [], [])
    assert c.orders_total_count() == 0
    assert c.price(BTC, PriceType.LAST) is None
    assert c.position_for_order(OPEN) is None


def test_prices_and_instruments():
    assert CACHE.price(BTC, PriceType.BID) == Price.from_str("2.0")
    assert CACHE.price(BTC, PriceType.LAST) == Price.from_str("2.0")
    assert CACHE.bar_types(AggregationSource.EXTERNAL) == [BARS]
    assert CACHE.bar_types(AggregationSource.INTERNAL) == []
    assert CACHE.bar_types(AggregationSource.EXTERNAL, BTC, PriceType.BID) == []
    assert CACHE.instrument(BTC).id == BTC
    assert CACHE.instrument(ETH) is None
    assert CACHE.instrument_ids() == [BTC]
    assert CACHE.instrument_ids(Venue("OTHER")) == []
    assert [i.id for i in CACHE.instruments(Venue("DERIBIT"))] == [BTC]


def ids(orders):
    return [order.client_order_id for order in orders]


def test_orders():
    c = CACHE
    assert ids(c.orders()) == [FILLED, OPEN]
    assert ids(c.orders_open()) == [OPEN]
    assert ids(c.orders_closed()) == [FILLED]
    assert (c.orders_emulated(), c.orders_inflight()) == ([], [])
    assert list(c.client_order_ids()) == [FILLED, OPEN]
    assert list(c.client_order_ids_open()) == [OPEN]
    assert list(c.client_order_ids_closed()) == [FILLED]
    assert (c.orders_total_count(), c.orders_open_count(), c.orders_closed_count()) == (2, 1, 1)
    assert (c.orders_emulated_count(), c.orders_inflight_count()) == (0, 0)
    assert c.orders(instrument_id=ETH) == []
    assert c.orders(strategy_id=StrategyId("S-002")) == []
    assert ids(c.orders(venue=Venue("DERIBIT"), strategy_id=StrategyId("S-001"))) == [FILLED, OPEN]
    assert ids(c.orders(side=OrderSide.SELL)) == [OPEN]
    assert c.orders_total_count(side=OrderSide.BUY) == 1


def test_one_order():
    c = CACHE
    assert c.order(OPEN).client_order_id == OPEN
    assert c.order(NONE) is None
    assert (c.order_exists(OPEN), c.order_exists(NONE)) == (True, False)
    assert (c.is_order_open(OPEN), c.is_order_closed(OPEN)) == (True, False)
    assert (c.is_order_open(FILLED), c.is_order_closed(FILLED)) == (False, True)
    assert (c.is_order_emulated(OPEN), c.is_order_inflight(OPEN)) == (False, False)
    assert c.is_order_pending_cancel_local(OPEN) is False
    assert c.venue_order_id(OPEN) == VenueOrderId("V-OPEN")
    assert c.client_order_id(VenueOrderId("V-OPEN")) == OPEN
    assert c.client_order_id(VenueOrderId("V-NONE")) is None
    assert c.strategy_id_for_order(OPEN) == StrategyId("S-001")
    assert c.strategy_ids() == [StrategyId("S-001")]
    assert c.exec_algorithm_ids() == []


def test_positions():
    c = CACHE
    position_id = PositionId("P-1")
    assert [p.id for p in c.positions()] == [position_id]
    assert [p.id for p in c.positions_open()] == [position_id]
    assert c.positions_closed() == []
    assert list(c.position_ids()) == [position_id]
    assert list(c.position_open_ids()) == [position_id]
    assert list(c.position_closed_ids()) == []
    assert (c.positions_total_count(), c.positions_open_count(),
            c.positions_closed_count()) == (1, 1, 0)
    assert c.position(position_id).instrument_id == BTC
    assert c.position_for_order(FILLED).id == position_id
    assert c.position_id(FILLED) == position_id
    assert c.strategy_id_for_position(position_id) == StrategyId("S-001")
    assert ids(c.orders_for_position(position_id)) == [FILLED]
    assert (c.position_exists(position_id), c.position_exists(PositionId("P-2"))) == (True, False)
    assert (c.is_position_open(position_id), c.is_position_closed(position_id)) == (True, False)


def test_the_cache_cannot_be_changed():
    for name in dir(Cache):
        assert not name.startswith(("add_", "update_", "delete_", "purge_", "clear")), name


def test_wrong_keys_are_refused():
    for name, function in inspect.getmembers(CACHE, inspect.ismethod):
        if name.startswith("_") or name in ("from_java",):
            continue
        parameters = [p for p in inspect.signature(function).parameters.values()
                      if p.default is p.empty and p.kind is p.POSITIONAL_OR_KEYWORD]
        if not parameters:
            continue
        try:
            function(*["text"] * len(parameters))
        except (TypeError, NotImplementedError):
            continue
        raise AssertionError(f"{name} took a wrong key")
