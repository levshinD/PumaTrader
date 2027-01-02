# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/common/src/python/cache.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The cache, which ``pumatrader.common`` exports."""

from pumatrader._instruments import instrument_from_java
from pumatrader._java import Wrapper
from pumatrader._java import check_type
from pumatrader._java import java_class
from pumatrader._java import to_java
from pumatrader._java import to_java_or_none
from pumatrader._java import to_unsigned
from pumatrader._orders import OrderList
from pumatrader._orders import Position
from pumatrader._orders import order_from_java
from pumatrader._types import AccountId
from pumatrader._types import AggregationSource
from pumatrader._types import Bar
from pumatrader._types import BarType
from pumatrader._types import ClientId
from pumatrader._types import ClientOrderId
from pumatrader._types import ExecAlgorithmId
from pumatrader._types import FundingRateUpdate
from pumatrader._types import IndexPriceUpdate
from pumatrader._types import InstrumentId
from pumatrader._types import MarkPriceUpdate
from pumatrader._types import OrderListId
from pumatrader._types import OrderSide
from pumatrader._types import PositionId
from pumatrader._types import PositionSide
from pumatrader._types import Price
from pumatrader._types import PriceType
from pumatrader._types import Quantity
from pumatrader._types import QuoteTick
from pumatrader._types import StrategyId
from pumatrader._types import TradeTick
from pumatrader._types import Venue
from pumatrader._types import VenueOrderId
from pumatrader._unsupported import unsupported

_JQueryFilter = java_class("io.pumatrader.common.cache.QueryFilter")


@unsupported(
    {
        "order books": ("order_book", "top_of_book", "has_order_book", "book_update_count",
                        "own_order_book"),
        "accounts": ("account", "account_for_venue", "account_id", "get_xrate", "get_mark_xrate"),
        "custom data": ("custom_data", "custom_data_at_index", "custom_data_history"),
        "synthetic instruments": ("synthetic", "synthetic_ids"),
        "instrument status data": (
            "instrument_status", "instrument_statuses", "instrument_close",
            "has_instrument_statuses", "has_instrument_close", "instrument_status_count"),
        "position snapshots": ("position_snapshots", "position_snapshot_bytes"),
    })
class Cache(Wrapper):
    """What the engine knows: market data, instruments, orders and positions. It is read-only.

    The lists are new ones, but the orders and positions in them are live views. A filter that is
    None matches everything.
    """

    # -- Market data -----------------------------------------------------------------------------

    def quote(self, instrument_id, index=0):
        """The quote at ``index``, 0 for the latest, or None."""
        return _optional(QuoteTick, self._java.quoteAtIndex(
            to_java(instrument_id, InstrumentId), to_unsigned(index, 31)))

    def quotes(self, instrument_id):
        """The cached quotes, latest first, or None if there are none."""
        found = self._java.quotes(to_java(instrument_id, InstrumentId))
        return None if found is None else [QuoteTick.from_java(item) for item in found]

    def quote_count(self, instrument_id):
        """How many quotes are cached."""
        return self._java.quoteCount(to_java(instrument_id, InstrumentId))

    def has_quotes(self, instrument_id):
        """Whether a quote is cached."""
        return self._java.hasQuotes(to_java(instrument_id, InstrumentId))

    def trade(self, instrument_id, index=0):
        """The trade at ``index``, 0 for the latest, or None."""
        return _optional(TradeTick, self._java.tradeAtIndex(
            to_java(instrument_id, InstrumentId), to_unsigned(index, 31)))

    def trades(self, instrument_id):
        """The cached trades, latest first, or None if there are none."""
        found = self._java.trades(to_java(instrument_id, InstrumentId))
        return None if found is None else [TradeTick.from_java(item) for item in found]

    def trade_count(self, instrument_id):
        """How many trades are cached."""
        return self._java.tradeCount(to_java(instrument_id, InstrumentId))

    def has_trades(self, instrument_id):
        """Whether a trade is cached."""
        return self._java.hasTrades(to_java(instrument_id, InstrumentId))

    def bar(self, bar_type, index=0):
        """The bar at ``index``, 0 for the latest, or None."""
        return _optional(Bar, self._java.barAtIndex(
            to_java(bar_type, BarType), to_unsigned(index, 31)))

    def bars(self, bar_type):
        """The cached bars, latest first, or None if there are none."""
        found = self._java.bars(to_java(bar_type, BarType))
        return None if found is None else [Bar.from_java(item) for item in found]

    def bar_count(self, bar_type):
        """How many bars are cached."""
        return self._java.barCount(to_java(bar_type, BarType))

    def has_bars(self, bar_type):
        """Whether a bar is cached."""
        return self._java.hasBars(to_java(bar_type, BarType))

    def mark_price(self, instrument_id, index=0):
        """The mark price at ``index``, 0 for the latest, or None."""
        return _optional(MarkPriceUpdate, self._java.markPriceAtIndex(
            to_java(instrument_id, InstrumentId), to_unsigned(index, 31)))

    def mark_prices(self, instrument_id):
        """The cached mark prices, latest first, or None if there are none."""
        found = self._java.markPrices(to_java(instrument_id, InstrumentId))
        return None if found is None else [MarkPriceUpdate.from_java(item) for item in found]

    def mark_price_count(self, instrument_id):
        """How many mark prices are cached."""
        return self._java.markPriceCount(to_java(instrument_id, InstrumentId))

    def has_mark_prices(self, instrument_id):
        """Whether a mark price is cached."""
        return self._java.hasMarkPrices(to_java(instrument_id, InstrumentId))

    def index_price(self, instrument_id, index=0):
        """The index price at ``index``, 0 for the latest, or None."""
        return _optional(IndexPriceUpdate, self._java.indexPriceAtIndex(
            to_java(instrument_id, InstrumentId), to_unsigned(index, 31)))

    def index_prices(self, instrument_id):
        """The cached index prices, latest first, or None if there are none."""
        found = self._java.indexPrices(to_java(instrument_id, InstrumentId))
        return None if found is None else [IndexPriceUpdate.from_java(item) for item in found]

    def index_price_count(self, instrument_id):
        """How many index prices are cached."""
        return self._java.indexPriceCount(to_java(instrument_id, InstrumentId))

    def has_index_prices(self, instrument_id):
        """Whether a index price is cached."""
        return self._java.hasIndexPrices(to_java(instrument_id, InstrumentId))

    def funding_rate(self, instrument_id, index=0):
        """The funding rate at ``index``, 0 for the latest, or None."""
        return _optional(FundingRateUpdate, self._java.fundingRateAtIndex(
            to_java(instrument_id, InstrumentId), to_unsigned(index, 31)))

    def funding_rates(self, instrument_id):
        """The cached funding rates, latest first, or None if there are none."""
        found = self._java.fundingRates(to_java(instrument_id, InstrumentId))
        return None if found is None else [FundingRateUpdate.from_java(item) for item in found]

    def funding_rate_count(self, instrument_id):
        """How many funding rates are cached."""
        return self._java.fundingRateCount(to_java(instrument_id, InstrumentId))

    def has_funding_rates(self, instrument_id):
        """Whether a funding rate is cached."""
        return self._java.hasFundingRates(to_java(instrument_id, InstrumentId))

    def bar_types(self, aggregation_source, instrument_id=None, price_type=None):
        """The bar types that have bars."""
        found = self._java.barTypes(
            to_java_or_none(instrument_id, InstrumentId), to_java_or_none(price_type, PriceType),
            to_java(aggregation_source, AggregationSource))
        return [BarType.from_java(item) for item in found]

    def price(self, instrument_id, price_type):
        """The latest price of this type, or None."""
        return _optional(Price, self._java.price(
            to_java(instrument_id, InstrumentId), to_java(price_type, PriceType)))

    # -- Instruments -----------------------------------------------------------------------------

    def instrument(self, instrument_id):
        """An instrument, or None."""
        java = self._java.instrument(to_java(instrument_id, InstrumentId))
        return None if java is None else instrument_from_java(java)

    def instrument_ids(self, venue=None):
        """The IDs of the instruments, of one venue or all."""
        return [InstrumentId.from_java(item)
                for item in self._java.instrumentIds(to_java_or_none(venue, Venue))]

    def instruments(self, venue=None):
        """The instruments, of one venue or all."""
        return [self.instrument(instrument_id) for instrument_id in self.instrument_ids(venue)]

    # -- Orders ----------------------------------------------------------------------------------

    def client_order_ids(self, venue=None, instrument_id=None, strategy_id=None, account_id=None):
        """The IDs of the orders."""
        return [ClientOrderId.from_java(item) for item in self._java.clientOrderIds(
            _filter(venue, instrument_id, strategy_id, account_id))]

    def client_order_ids_open(self, venue=None, instrument_id=None, strategy_id=None,
                              account_id=None):
        """The IDs of the open orders."""
        return [ClientOrderId.from_java(item) for item in self._java.clientOrderIdsOpen(
            _filter(venue, instrument_id, strategy_id, account_id))]

    def client_order_ids_closed(self, venue=None, instrument_id=None, strategy_id=None,
                                account_id=None):
        """The IDs of the closed orders."""
        return [ClientOrderId.from_java(item) for item in self._java.clientOrderIdsClosed(
            _filter(venue, instrument_id, strategy_id, account_id))]

    def client_order_ids_emulated(self, venue=None, instrument_id=None, strategy_id=None,
                                  account_id=None):
        """The IDs of the emulated orders."""
        return [ClientOrderId.from_java(item) for item in self._java.clientOrderIdsEmulated(
            _filter(venue, instrument_id, strategy_id, account_id))]

    def client_order_ids_inflight(self, venue=None, instrument_id=None, strategy_id=None,
                                  account_id=None):
        """The IDs of the orders waiting for the venue."""
        return [ClientOrderId.from_java(item) for item in self._java.clientOrderIdsInflight(
            _filter(venue, instrument_id, strategy_id, account_id))]

    def orders(self, venue=None, instrument_id=None, strategy_id=None, account_id=None, side=None):
        """The orders."""
        return [order_from_java(item) for item in self._java.orders(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))]

    def orders_open(self, venue=None, instrument_id=None, strategy_id=None,
                    account_id=None, side=None):
        """The orders open at the venue."""
        return [order_from_java(item) for item in self._java.ordersOpen(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))]

    def orders_closed(self, venue=None, instrument_id=None, strategy_id=None,
                      account_id=None, side=None):
        """The orders that are done."""
        return [order_from_java(item) for item in self._java.ordersClosed(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))]

    def orders_emulated(self, venue=None, instrument_id=None, strategy_id=None,
                        account_id=None, side=None):
        """The orders that the engine holds until a trigger."""
        return [order_from_java(item) for item in self._java.ordersEmulated(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))]

    def orders_inflight(self, venue=None, instrument_id=None, strategy_id=None,
                        account_id=None, side=None):
        """The orders waiting for the venue's answer."""
        return [order_from_java(item) for item in self._java.ordersInflight(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))]

    def orders_total_count(self, venue=None, instrument_id=None, strategy_id=None,
                           account_id=None, side=None):
        """How many orders there are."""
        return self._java.ordersTotalCount(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))

    def orders_open_count(self, venue=None, instrument_id=None, strategy_id=None,
                          account_id=None, side=None):
        """How many open orders there are."""
        return self._java.ordersOpenCount(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))

    def orders_closed_count(self, venue=None, instrument_id=None, strategy_id=None,
                            account_id=None, side=None):
        """How many closed orders there are."""
        return self._java.ordersClosedCount(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))

    def orders_emulated_count(self, venue=None, instrument_id=None, strategy_id=None,
                              account_id=None, side=None):
        """How many emulated orders there are."""
        return self._java.ordersEmulatedCount(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))

    def orders_inflight_count(self, venue=None, instrument_id=None, strategy_id=None,
                              account_id=None, side=None):
        """How many orders waiting for the venue there are."""
        return self._java.ordersInflightCount(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))

    def order(self, client_order_id):
        """An order, or None."""
        java = self._java.order(to_java(client_order_id, ClientOrderId))
        return None if java is None else order_from_java(java)

    def client_order_id(self, venue_order_id):
        """The ID of the order with this venue order ID, or None."""
        return _optional(ClientOrderId, self._java.clientOrderId(
            to_java(venue_order_id, VenueOrderId)))

    def venue_order_id(self, client_order_id):
        """The venue's ID of an order, or None."""
        return _optional(VenueOrderId, self._java.venueOrderId(
            to_java(client_order_id, ClientOrderId)))

    def client_id(self, client_order_id):
        """The client that an order was sent to, or None."""
        return _optional(ClientId, self._java.clientId(
            to_java(client_order_id, ClientOrderId)))

    def strategy_id_for_order(self, client_order_id):
        """The strategy of an order, or None."""
        return _optional(StrategyId, self._java.strategyIdForOrder(
            to_java(client_order_id, ClientOrderId)))

    def order_exists(self, client_order_id):
        """Whether an order is cached."""
        return self._java.orderExists(to_java(client_order_id, ClientOrderId))

    def is_order_open(self, client_order_id):
        """Whether an order is open at the venue."""
        return self._java.isOrderOpen(to_java(client_order_id, ClientOrderId))

    def is_order_closed(self, client_order_id):
        """Whether an order is done."""
        return self._java.isOrderClosed(to_java(client_order_id, ClientOrderId))

    def is_order_emulated(self, client_order_id):
        """Whether an order is emulated."""
        return self._java.isOrderEmulated(to_java(client_order_id, ClientOrderId))

    def is_order_inflight(self, client_order_id):
        """Whether an order waits for the venue."""
        return self._java.isOrderInflight(to_java(client_order_id, ClientOrderId))

    def is_order_pending_cancel_local(self, client_order_id):
        """Whether an order is being canceled by a command."""
        return self._java.isOrderPendingCancelLocal(to_java(client_order_id, ClientOrderId))

    def orders_for_position(self, position_id):
        """The orders of a position."""
        return [order_from_java(item) for item in self._java.ordersForPosition(
            to_java(position_id, PositionId))]

    def orders_for_exec_algorithm(self, exec_algorithm_id, venue=None, instrument_id=None,
                                  strategy_id=None,
                                  account_id=None, side=None):
        """The orders of an execution algorithm."""
        return [order_from_java(item) for item in self._java.ordersForExecAlgorithm(
            to_java(exec_algorithm_id, ExecAlgorithmId),
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, OrderSide))]

    def orders_for_exec_spawn(self, exec_spawn_id):
        """The orders that came from one order."""
        return [order_from_java(item) for item in self._java.ordersForExecSpawn(
            to_java(exec_spawn_id, ClientOrderId))]

    def exec_spawn_total_quantity(self, exec_spawn_id, active_only):
        """The total quantity of the orders that came from one order, or None."""
        return _optional(Quantity, self._java.execSpawnTotalQuantity(
            to_java(exec_spawn_id, ClientOrderId), check_type(active_only, bool)))

    def exec_spawn_total_filled_qty(self, exec_spawn_id, active_only):
        """The total filled quantity of the orders that came from one order, or None."""
        return _optional(Quantity, self._java.execSpawnTotalFilledQty(
            to_java(exec_spawn_id, ClientOrderId), check_type(active_only, bool)))

    def exec_spawn_total_leaves_qty(self, exec_spawn_id, active_only):
        """The total quantity left of the orders that came from one order, or None."""
        return _optional(Quantity, self._java.execSpawnTotalLeavesQty(
            to_java(exec_spawn_id, ClientOrderId), check_type(active_only, bool)))

    def order_list(self, order_list_id):
        """An order list, or None."""
        return _optional(OrderList, self._java.orderList(to_java(order_list_id, OrderListId)))

    def order_lists(self, venue=None, instrument_id=None, strategy_id=None, account_id=None):
        """The order lists."""
        return [OrderList.from_java(item) for item in self._java.orderLists(
            _filter(venue, instrument_id, strategy_id, account_id))]

    def order_list_exists(self, order_list_id):
        """Whether an order list is cached."""
        return self._java.orderListExists(to_java(order_list_id, OrderListId))

    def strategy_ids(self):
        """The strategies that have orders or positions."""
        return [StrategyId.from_java(item) for item in self._java.strategyIds()]

    def exec_algorithm_ids(self):
        """The execution algorithms that have orders."""
        return [ExecAlgorithmId.from_java(item) for item in self._java.execAlgorithmIds()]

    # -- Positions -------------------------------------------------------------------------------

    def position_ids(self, venue=None, instrument_id=None, strategy_id=None, account_id=None):
        """The IDs of the positions."""
        return [PositionId.from_java(item) for item in self._java.positionIds(
            _filter(venue, instrument_id, strategy_id, account_id))]

    def position_open_ids(self, venue=None, instrument_id=None, strategy_id=None, account_id=None):
        """The IDs of the open positions."""
        return [PositionId.from_java(item) for item in self._java.positionOpenIds(
            _filter(venue, instrument_id, strategy_id, account_id))]

    def position_closed_ids(self, venue=None, instrument_id=None, strategy_id=None,
                            account_id=None):
        """The IDs of the closed positions."""
        return [PositionId.from_java(item) for item in self._java.positionClosedIds(
            _filter(venue, instrument_id, strategy_id, account_id))]

    def positions(self, venue=None, instrument_id=None, strategy_id=None,
                  account_id=None, side=None):
        """The positions."""
        return [Position.from_java(item) for item in self._java.positions(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, PositionSide))]

    def positions_open(self, venue=None, instrument_id=None, strategy_id=None,
                       account_id=None, side=None):
        """The open positions."""
        return [Position.from_java(item) for item in self._java.positionsOpen(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, PositionSide))]

    def positions_closed(self, venue=None, instrument_id=None, strategy_id=None,
                         account_id=None, side=None):
        """The closed positions."""
        return [Position.from_java(item) for item in self._java.positionsClosed(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, PositionSide))]

    def positions_total_count(self, venue=None, instrument_id=None, strategy_id=None,
                              account_id=None, side=None):
        """How many positions there are."""
        return self._java.positionsTotalCount(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, PositionSide))

    def positions_open_count(self, venue=None, instrument_id=None, strategy_id=None,
                             account_id=None, side=None):
        """How many open positions there are."""
        return self._java.positionsOpenCount(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, PositionSide))

    def positions_closed_count(self, venue=None, instrument_id=None, strategy_id=None,
                               account_id=None, side=None):
        """How many closed positions there are."""
        return self._java.positionsClosedCount(
            _filter(venue, instrument_id, strategy_id, account_id),
            to_java_or_none(side, PositionSide))

    def position(self, position_id):
        """A position, or None."""
        return _optional(Position, self._java.position(to_java(position_id, PositionId)))

    def position_for_order(self, client_order_id):
        """The position of an order, or None."""
        return _optional(Position, self._java.positionForOrder(
            to_java(client_order_id, ClientOrderId)))

    def position_id(self, client_order_id):
        """The ID of the position of an order, or None."""
        return _optional(PositionId, self._java.positionId(
            to_java(client_order_id, ClientOrderId)))

    def strategy_id_for_position(self, position_id):
        """The strategy of a position, or None."""
        return _optional(StrategyId,
            self._java.strategyIdForPosition(to_java(position_id, PositionId)))

    def position_exists(self, position_id):
        """Whether a position is cached."""
        return self._java.positionExists(to_java(position_id, PositionId))

    def is_position_open(self, position_id):
        """Whether a position is open."""
        return self._java.isPositionOpen(to_java(position_id, PositionId))

    def is_position_closed(self, position_id):
        """Whether a position is closed."""
        return self._java.isPositionClosed(to_java(position_id, PositionId))


def _optional(wrapper, java):
    return None if java is None else wrapper.from_java(java)


def _filter(venue, instrument_id, strategy_id, account_id):
    return _JQueryFilter(
        to_java_or_none(venue, Venue), to_java_or_none(instrument_id, InstrumentId),
        to_java_or_none(strategy_id, StrategyId), to_java_or_none(account_id, AccountId))
