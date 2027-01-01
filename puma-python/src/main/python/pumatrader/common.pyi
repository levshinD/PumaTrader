# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/python/nautilus_trader/common/__init__.pyi @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
from collections.abc import Callable
from collections.abc import Iterator
from collections.abc import Mapping
from collections.abc import Sequence
from datetime import datetime
from datetime import timedelta
from decimal import Decimal
from typing import Any
from typing import Self

from pumatrader.core import UUID4
from pumatrader.model import AccountId
from pumatrader.model import ActorId
from pumatrader.model import AggregationSource
from pumatrader.model import Bar
from pumatrader.model import BarType
from pumatrader.model import ClientId
from pumatrader.model import ClientOrderId
from pumatrader.model import ContingencyType
from pumatrader.model import ExecAlgorithmId
from pumatrader.model import FundingRateUpdate
from pumatrader.model import IndexPriceUpdate
from pumatrader.model import Instrument
from pumatrader.model import InstrumentId
from pumatrader.model import LimitOrder
from pumatrader.model import MarkPriceUpdate
from pumatrader.model import MarketOrder
from pumatrader.model import Order
from pumatrader.model import OrderList
from pumatrader.model import OrderListId
from pumatrader.model import OrderSide
from pumatrader.model import OrderType
from pumatrader.model import Position
from pumatrader.model import PositionId
from pumatrader.model import PositionSide
from pumatrader.model import Price
from pumatrader.model import PriceType
from pumatrader.model import Quantity
from pumatrader.model import QuoteTick
from pumatrader.model import StopLimitOrder
from pumatrader.model import StopMarketOrder
from pumatrader.model import StrategyId
from pumatrader.model import TimeInForce
from pumatrader.model import TradeTick
from pumatrader.model import TraderId
from pumatrader.model import TrailingOffsetType
from pumatrader.model import TriggerType
from pumatrader.model import Venue
from pumatrader.model import VenueOrderId


class Cache:
    def bar(self, bar_type: BarType, index: int = ...) -> Bar | None: ...
    def bar_count(self, bar_type: BarType) -> int: ...
    def bar_types(
        self,
        aggregation_source: AggregationSource,
        instrument_id: InstrumentId | None = ...,
        price_type: PriceType | None = ...,
    ) -> list[BarType]: ...
    def bars(self, bar_type: BarType) -> list[Bar] | None: ...
    def client_id(self, client_order_id: ClientOrderId) -> ClientId | None: ...
    def client_order_id(self, venue_order_id: VenueOrderId) -> ClientOrderId | None: ...
    def client_order_ids(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
    ) -> list[ClientOrderId]: ...
    def client_order_ids_closed(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
    ) -> list[ClientOrderId]: ...
    def client_order_ids_emulated(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
    ) -> list[ClientOrderId]: ...
    def client_order_ids_inflight(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
    ) -> list[ClientOrderId]: ...
    def client_order_ids_open(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
    ) -> list[ClientOrderId]: ...
    def exec_algorithm_ids(self) -> list[ExecAlgorithmId]: ...
    def exec_spawn_total_filled_qty(
        self,
        exec_spawn_id: ClientOrderId,
        active_only: bool,
    ) -> Quantity | None: ...
    def exec_spawn_total_leaves_qty(
        self,
        exec_spawn_id: ClientOrderId,
        active_only: bool,
    ) -> Quantity | None: ...
    def exec_spawn_total_quantity(
        self,
        exec_spawn_id: ClientOrderId,
        active_only: bool,
    ) -> Quantity | None: ...
    def funding_rate(
        self,
        instrument_id: InstrumentId,
        index: int = ...,
    ) -> FundingRateUpdate | None: ...
    def funding_rate_count(self, instrument_id: InstrumentId) -> int: ...
    def funding_rates(self, instrument_id: InstrumentId) -> list[FundingRateUpdate] | None: ...
    def has_bars(self, bar_type: BarType) -> bool: ...
    def has_funding_rates(self, instrument_id: InstrumentId) -> bool: ...
    def has_index_prices(self, instrument_id: InstrumentId) -> bool: ...
    def has_mark_prices(self, instrument_id: InstrumentId) -> bool: ...
    def has_quotes(self, instrument_id: InstrumentId) -> bool: ...
    def has_trades(self, instrument_id: InstrumentId) -> bool: ...
    def index_price(
        self,
        instrument_id: InstrumentId,
        index: int = ...,
    ) -> IndexPriceUpdate | None: ...
    def index_price_count(self, instrument_id: InstrumentId) -> int: ...
    def index_prices(self, instrument_id: InstrumentId) -> list[IndexPriceUpdate] | None: ...
    def instrument(self, instrument_id: InstrumentId) -> Instrument | None: ...
    def instrument_ids(self, venue: Venue | None = ...) -> list[InstrumentId]: ...
    def instruments(self, venue: Venue | None = ...) -> list[Instrument]: ...
    def is_order_closed(self, client_order_id: ClientOrderId) -> bool: ...
    def is_order_emulated(self, client_order_id: ClientOrderId) -> bool: ...
    def is_order_inflight(self, client_order_id: ClientOrderId) -> bool: ...
    def is_order_open(self, client_order_id: ClientOrderId) -> bool: ...
    def is_order_pending_cancel_local(self, client_order_id: ClientOrderId) -> bool: ...
    def is_position_closed(self, position_id: PositionId) -> bool: ...
    def is_position_open(self, position_id: PositionId) -> bool: ...
    def mark_price(
        self,
        instrument_id: InstrumentId,
        index: int = ...,
    ) -> MarkPriceUpdate | None: ...
    def mark_price_count(self, instrument_id: InstrumentId) -> int: ...
    def mark_prices(self, instrument_id: InstrumentId) -> list[MarkPriceUpdate] | None: ...
    def order(self, client_order_id: ClientOrderId) -> Order | None: ...
    def order_exists(self, client_order_id: ClientOrderId) -> bool: ...
    def order_list(self, order_list_id: OrderListId) -> OrderList | None: ...
    def order_list_exists(self, order_list_id: OrderListId) -> bool: ...
    def order_lists(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
    ) -> list[OrderList]: ...
    def orders(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> list[Order]: ...
    def orders_closed(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> list[Order]: ...
    def orders_closed_count(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> int: ...
    def orders_emulated(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> list[Order]: ...
    def orders_emulated_count(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> int: ...
    def orders_for_exec_algorithm(
        self,
        exec_algorithm_id: ExecAlgorithmId,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> list[Order]: ...
    def orders_for_exec_spawn(self, exec_spawn_id: ClientOrderId) -> list[Order]: ...
    def orders_for_position(self, position_id: PositionId) -> list[Order]: ...
    def orders_inflight(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> list[Order]: ...
    def orders_inflight_count(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> int: ...
    def orders_open(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> list[Order]: ...
    def orders_open_count(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> int: ...
    def orders_total_count(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: OrderSide | None = ...,
    ) -> int: ...
    def position(self, position_id: PositionId) -> Position | None: ...
    def position_closed_ids(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
    ) -> list[PositionId]: ...
    def position_exists(self, position_id: PositionId) -> bool: ...
    def position_for_order(self, client_order_id: ClientOrderId) -> Position | None: ...
    def position_id(self, client_order_id: ClientOrderId) -> PositionId | None: ...
    def position_ids(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
    ) -> list[PositionId]: ...
    def position_open_ids(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
    ) -> list[PositionId]: ...
    def positions(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: PositionSide | None = ...,
    ) -> list[Position]: ...
    def positions_closed(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: PositionSide | None = ...,
    ) -> list[Position]: ...
    def positions_closed_count(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: PositionSide | None = ...,
    ) -> int: ...
    def positions_open(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: PositionSide | None = ...,
    ) -> list[Position]: ...
    def positions_open_count(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: PositionSide | None = ...,
    ) -> int: ...
    def positions_total_count(
        self,
        venue: Venue | None = ...,
        instrument_id: InstrumentId | None = ...,
        strategy_id: StrategyId | None = ...,
        account_id: AccountId | None = ...,
        side: PositionSide | None = ...,
    ) -> int: ...
    def price(self, instrument_id: InstrumentId, price_type: PriceType) -> Price | None: ...
    def quote(self, instrument_id: InstrumentId, index: int = ...) -> QuoteTick | None: ...
    def quote_count(self, instrument_id: InstrumentId) -> int: ...
    def quotes(self, instrument_id: InstrumentId) -> list[QuoteTick] | None: ...
    def strategy_id_for_order(self, client_order_id: ClientOrderId) -> StrategyId | None: ...
    def strategy_id_for_position(self, position_id: PositionId) -> StrategyId | None: ...
    def strategy_ids(self) -> list[StrategyId]: ...
    def trade(self, instrument_id: InstrumentId, index: int = ...) -> TradeTick | None: ...
    def trade_count(self, instrument_id: InstrumentId) -> int: ...
    def trades(self, instrument_id: InstrumentId) -> list[TradeTick] | None: ...
    def venue_order_id(self, client_order_id: ClientOrderId) -> VenueOrderId | None: ...


class Clock:
    def cancel_timer(self, name: str) -> None: ...
    def cancel_timers(self) -> None: ...
    def next_time_ns(self, name: str) -> int | None: ...
    def set_time_alert(
        self,
        name: str,
        alert_time: datetime,
        callback: Callable[[TimeEvent], None] | None = ...,
        allow_past: bool | None = ...,
    ) -> None: ...
    def set_time_alert_ns(
        self,
        name: str,
        alert_time_ns: int,
        callback: Callable[[TimeEvent], None] | None = ...,
        allow_past: bool | None = ...,
    ) -> None: ...
    def set_timer(
        self,
        name: str,
        interval: timedelta,
        start_time: datetime | None = ...,
        stop_time: datetime | None = ...,
        callback: Callable[[TimeEvent], None] | None = ...,
        allow_past: bool | None = ...,
        fire_immediately: bool | None = ...,
    ) -> None: ...
    def set_timer_ns(
        self,
        name: str,
        interval_ns: int,
        start_time_ns: int | None = ...,
        stop_time_ns: int | None = ...,
        callback: Callable[[TimeEvent], None] | None = ...,
        allow_past: bool | None = ...,
        fire_immediately: bool | None = ...,
    ) -> None: ...
    def timer_count(self) -> int: ...
    def timer_names(self) -> list[str]: ...
    def timestamp(self) -> float: ...
    def timestamp_ms(self) -> int: ...
    def timestamp_ns(self) -> int: ...
    def timestamp_us(self) -> int: ...
    def utc_now(self) -> datetime: ...


class ComponentState:
    DEGRADED: ComponentState
    DEGRADING: ComponentState
    DISPOSED: ComponentState
    DISPOSING: ComponentState
    FAULTED: ComponentState
    FAULTING: ComponentState
    PRE_INITIALIZED: ComponentState
    READY: ComponentState
    RESETTING: ComponentState
    RESUMING: ComponentState
    RUNNING: ComponentState
    STARTING: ComponentState
    STOPPED: ComponentState
    STOPPING: ComponentState
    @property
    def name(self) -> str: ...
    @property
    def value(self) -> int: ...
    def __new__(cls, value: str) -> Self: ...
    @classmethod
    def from_str(cls, data: str) -> ComponentState: ...
    @classmethod
    def variants(cls) -> Iterator[ComponentState]: ...
    def __int__(self) -> int: ...


class DataActor:
    @property
    def actor_id(self) -> ActorId: ...
    @property
    def cache(self) -> Cache: ...
    @property
    def clock(self) -> Clock: ...
    @property
    def config(self) -> Any: ...
    @property
    def log(self) -> Logger: ...
    @property
    def trader_id(self) -> TraderId | None: ...
    def __init__(self, config: Any = ...) -> None: ...
    def __new__(cls, config: Any = ...) -> Self: ...
    def degrade(self) -> None: ...
    def dispose(self) -> None: ...
    def fault(self) -> None: ...
    def has_pending_requests(self) -> bool: ...
    def is_degraded(self) -> bool: ...
    def is_disposed(self) -> bool: ...
    def is_faulted(self) -> bool: ...
    def is_pending_request(self, request_id: str | UUID4) -> bool: ...
    def is_ready(self) -> bool: ...
    def is_running(self) -> bool: ...
    def is_stopped(self) -> bool: ...
    def load(self, state: dict[str, bytes]) -> None: ...
    def on_bar(self, bar: Bar) -> None: ...
    def on_data_response(self, response: DataResponse) -> None: ...
    def on_degrade(self) -> None: ...
    def on_dispose(self) -> None: ...
    def on_fault(self) -> None: ...
    def on_funding_rate(self, funding_rate: FundingRateUpdate) -> None: ...
    def on_historical_bars(self, bars: list[Bar]) -> None: ...
    def on_historical_funding_rates(self, funding_rates: list[FundingRateUpdate]) -> None: ...
    def on_historical_quotes(self, quotes: list[QuoteTick]) -> None: ...
    def on_historical_trades(self, trades: list[TradeTick]) -> None: ...
    def on_index_price(self, index_price: IndexPriceUpdate) -> None: ...
    def on_instrument(self, instrument: Instrument) -> None: ...
    def on_load(self, state: dict[str, bytes]) -> None: ...
    def on_mark_price(self, mark_price: MarkPriceUpdate) -> None: ...
    def on_quote(self, quote: QuoteTick) -> None: ...
    def on_reset(self) -> None: ...
    def on_resume(self) -> None: ...
    def on_save(self) -> dict[str, bytes]: ...
    def on_start(self) -> None: ...
    def on_stop(self) -> None: ...
    def on_time_event(self, event: TimeEvent) -> None: ...
    def on_trade(self, trade: TradeTick) -> None: ...
    def pending_requests(self) -> set[str]: ...
    def request_bars(
        self,
        bar_type: BarType | Sequence[BarType],
        start: datetime | None = ...,
        end: datetime | None = ...,
        limit: int | None = ...,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
        callback: Callable[[str], None] | None = ...,
    ) -> str: ...
    def request_funding_rates(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        start: datetime | None = ...,
        end: datetime | None = ...,
        limit: int | None = ...,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
        callback: Callable[[str], None] | None = ...,
    ) -> str: ...
    def request_instrument(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        start: datetime | None = ...,
        end: datetime | None = ...,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
        callback: Callable[[str], None] | None = ...,
    ) -> str: ...
    def request_instruments(
        self,
        venue: Venue | None = ...,
        start: datetime | None = ...,
        end: datetime | None = ...,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
        callback: Callable[[str], None] | None = ...,
    ) -> str: ...
    def request_join(
        self,
        request_ids: Sequence[str | UUID4],
        callback: Callable[[str], None] | None = ...,
        request_id: str | UUID4 | None = ...,
    ) -> str: ...
    def request_quotes(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        start: datetime | None = ...,
        end: datetime | None = ...,
        limit: int | None = ...,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
        callback: Callable[[str], None] | None = ...,
    ) -> str: ...
    def request_trades(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        start: datetime | None = ...,
        end: datetime | None = ...,
        limit: int | None = ...,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
        callback: Callable[[str], None] | None = ...,
    ) -> str: ...
    def reset(self) -> None: ...
    def resume(self) -> None: ...
    def save(self) -> dict[str, bytes]: ...
    def shutdown_system(self, reason: str | None = ...) -> None: ...
    def start(self) -> None: ...
    def state(self) -> ComponentState: ...
    def stop(self) -> None: ...
    def subscribe_bars(
        self,
        bar_type: BarType | Sequence[BarType],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def subscribe_funding_rates(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def subscribe_index_prices(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def subscribe_instrument(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def subscribe_instruments(
        self,
        venue: Venue,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def subscribe_mark_prices(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def subscribe_quotes(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def subscribe_trades(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def unsubscribe_bars(
        self,
        bar_type: BarType | Sequence[BarType],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def unsubscribe_funding_rates(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def unsubscribe_index_prices(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def unsubscribe_instrument(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def unsubscribe_instruments(
        self,
        venue: Venue,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def unsubscribe_mark_prices(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def unsubscribe_quotes(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def unsubscribe_trades(
        self,
        instrument_id: InstrumentId | Sequence[InstrumentId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...


class DataActorConfig:
    def __init__(self, *args: Any, **kwargs: Any) -> None: ...
    def __new__(
        cls,
        actor_id: ActorId | None = ...,
        log_events: bool = ...,
        log_commands: bool = ...,
        **_kwargs: Any,
    ) -> Self: ...


class DataResponse:
    @property
    def client_id(self) -> ClientId | None: ...
    @property
    def completed(self) -> bool: ...
    @property
    def correlation_id(self) -> str: ...
    @property
    def data(self) -> Any: ...
    @property
    def end(self) -> int | None: ...
    @property
    def failure_reason(self) -> str | None: ...
    @property
    def kind(self) -> str | None: ...
    @property
    def params(self) -> dict[str, Any] | None: ...
    @property
    def start(self) -> int | None: ...
    @property
    def sub_correlation_id(self) -> str | None: ...
    @property
    def ts_init(self) -> int | None: ...


class Logger:
    def debug(self, message: str) -> None: ...
    def error(self, message: str) -> None: ...
    def info(self, message: str) -> None: ...
    def trace(self, message: str) -> None: ...
    def warning(self, message: str) -> None: ...


class OrderFactory:
    @property
    def strategy_id(self) -> StrategyId: ...
    @property
    def trader_id(self) -> TraderId: ...
    def bracket(
        self,
        instrument_id: InstrumentId,
        order_side: OrderSide,
        quantity: Quantity,
        quote_quantity: bool = ...,
        emulation_trigger: TriggerType | None = ...,
        trigger_instrument_id: InstrumentId | None = ...,
        contingency_type: ContingencyType = ...,
        entry_order_type: OrderType = ...,
        entry_price: Price | None = ...,
        entry_trigger_price: Price | None = ...,
        expire_time: int | None = ...,
        time_in_force: TimeInForce = ...,
        entry_post_only: bool = ...,
        entry_exec_algorithm_id: ExecAlgorithmId | None = ...,
        entry_exec_algorithm_params: Mapping[str, str] | None = ...,
        entry_tags: Sequence[str] | None = ...,
        entry_client_order_id: ClientOrderId | None = ...,
        tp_order_type: OrderType = ...,
        tp_price: Price | None = ...,
        tp_trigger_price: Price | None = ...,
        tp_trigger_type: TriggerType = ...,
        tp_activation_price: Price | None = ...,
        tp_trailing_offset: Decimal | None = ...,
        tp_trailing_offset_type: TrailingOffsetType = ...,
        tp_limit_offset: Decimal | None = ...,
        tp_time_in_force: TimeInForce = ...,
        tp_post_only: bool = ...,
        tp_exec_algorithm_id: ExecAlgorithmId | None = ...,
        tp_exec_algorithm_params: Mapping[str, str] | None = ...,
        tp_tags: Sequence[str] | None = ...,
        tp_client_order_id: ClientOrderId | None = ...,
        sl_order_type: OrderType = ...,
        sl_trigger_price: Price | None = ...,
        sl_trigger_type: TriggerType = ...,
        sl_activation_price: Price | None = ...,
        sl_trailing_offset: Decimal | None = ...,
        sl_trailing_offset_type: TrailingOffsetType = ...,
        sl_time_in_force: TimeInForce = ...,
        sl_exec_algorithm_id: ExecAlgorithmId | None = ...,
        sl_exec_algorithm_params: Mapping[str, str] | None = ...,
        sl_tags: Sequence[str] | None = ...,
        sl_client_order_id: ClientOrderId | None = ...,
        tp_reduce_only: bool = ...,
        sl_reduce_only: bool = ...,
    ) -> list[Order]: ...
    def generate_client_order_id(self) -> ClientOrderId: ...
    def generate_order_list_id(self) -> OrderListId: ...
    def get_client_order_id_count(self) -> int: ...
    def get_order_list_id_count(self) -> int: ...
    def limit(
        self,
        instrument_id: InstrumentId,
        order_side: OrderSide,
        quantity: Quantity,
        price: Price,
        time_in_force: TimeInForce | None = ...,
        expire_time: int | None = ...,
        post_only: bool | None = ...,
        reduce_only: bool | None = ...,
        quote_quantity: bool | None = ...,
        display_qty: Quantity | None = ...,
        emulation_trigger: TriggerType | None = ...,
        trigger_instrument_id: InstrumentId | None = ...,
        exec_algorithm_id: ExecAlgorithmId | None = ...,
        exec_algorithm_params: Mapping[str, str] | None = ...,
        tags: Sequence[str] | None = ...,
        client_order_id: ClientOrderId | None = ...,
    ) -> LimitOrder: ...
    def market(
        self,
        instrument_id: InstrumentId,
        order_side: OrderSide,
        quantity: Quantity,
        time_in_force: TimeInForce | None = ...,
        reduce_only: bool | None = ...,
        quote_quantity: bool | None = ...,
        exec_algorithm_id: ExecAlgorithmId | None = ...,
        exec_algorithm_params: Mapping[str, str] | None = ...,
        tags: Sequence[str] | None = ...,
        client_order_id: ClientOrderId | None = ...,
    ) -> MarketOrder: ...
    def reset(self) -> None: ...
    def stop_limit(
        self,
        instrument_id: InstrumentId,
        order_side: OrderSide,
        quantity: Quantity,
        price: Price,
        trigger_price: Price,
        trigger_type: TriggerType | None = ...,
        time_in_force: TimeInForce | None = ...,
        expire_time: int | None = ...,
        post_only: bool | None = ...,
        reduce_only: bool | None = ...,
        quote_quantity: bool | None = ...,
        display_qty: Quantity | None = ...,
        emulation_trigger: TriggerType | None = ...,
        trigger_instrument_id: InstrumentId | None = ...,
        exec_algorithm_id: ExecAlgorithmId | None = ...,
        exec_algorithm_params: Mapping[str, str] | None = ...,
        tags: Sequence[str] | None = ...,
        client_order_id: ClientOrderId | None = ...,
    ) -> StopLimitOrder: ...
    def stop_market(
        self,
        instrument_id: InstrumentId,
        order_side: OrderSide,
        quantity: Quantity,
        trigger_price: Price,
        trigger_type: TriggerType | None = ...,
        time_in_force: TimeInForce | None = ...,
        expire_time: int | None = ...,
        reduce_only: bool | None = ...,
        quote_quantity: bool | None = ...,
        display_qty: Quantity | None = ...,
        emulation_trigger: TriggerType | None = ...,
        trigger_instrument_id: InstrumentId | None = ...,
        exec_algorithm_id: ExecAlgorithmId | None = ...,
        exec_algorithm_params: Mapping[str, str] | None = ...,
        tags: Sequence[str] | None = ...,
        client_order_id: ClientOrderId | None = ...,
    ) -> StopMarketOrder: ...


class TimeEvent:
    @property
    def event_id(self) -> UUID4: ...
    @property
    def name(self) -> str: ...
    @property
    def ts_event(self) -> int: ...
    @property
    def ts_init(self) -> int: ...
    def __new__(cls, name: str, event_id: UUID4, ts_event: int, ts_init: int) -> Self: ...
