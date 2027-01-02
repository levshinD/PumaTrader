# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/python/nautilus_trader/trading/__init__.pyi @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
from collections.abc import Callable
from collections.abc import Mapping
from collections.abc import Sequence
from datetime import datetime
from typing import Any
from typing import Self

from pumatrader.common import Cache
from pumatrader.common import Clock
from pumatrader.common import ComponentState
from pumatrader.common import DataResponse
from pumatrader.common import Logger
from pumatrader.common import OrderFactory
from pumatrader.common import TimeEvent
from pumatrader.core import UUID4
from pumatrader.model import AccountId
from pumatrader.model import Bar
from pumatrader.model import BarType
from pumatrader.model import ClientId
from pumatrader.model import ClientOrderId
from pumatrader.model import FundingRateUpdate
from pumatrader.model import IndexPriceUpdate
from pumatrader.model import Instrument
from pumatrader.model import InstrumentId
from pumatrader.model import MarkPriceUpdate
from pumatrader.model import OmsType
from pumatrader.model import Order
from pumatrader.model import OrderAccepted
from pumatrader.model import OrderCancelDenied
from pumatrader.model import OrderCancelRejected
from pumatrader.model import OrderCanceled
from pumatrader.model import OrderDenied
from pumatrader.model import OrderEmulated
from pumatrader.model import OrderEvent
from pumatrader.model import OrderExpired
from pumatrader.model import OrderFillVoided
from pumatrader.model import OrderFilled
from pumatrader.model import OrderInitialized
from pumatrader.model import OrderList
from pumatrader.model import OrderModifyDenied
from pumatrader.model import OrderModifyRejected
from pumatrader.model import OrderPendingCancel
from pumatrader.model import OrderPendingUpdate
from pumatrader.model import OrderRejected
from pumatrader.model import OrderReleased
from pumatrader.model import OrderSide
from pumatrader.model import OrderSubmitted
from pumatrader.model import OrderTriggered
from pumatrader.model import OrderUpdated
from pumatrader.model import Position
from pumatrader.model import PositionChanged
from pumatrader.model import PositionClosed
from pumatrader.model import PositionEvent
from pumatrader.model import PositionId
from pumatrader.model import PositionOpened
from pumatrader.model import PositionSide
from pumatrader.model import Price
from pumatrader.model import Quantity
from pumatrader.model import QuoteTick
from pumatrader.model import StrategyId
from pumatrader.model import TimeInForce
from pumatrader.model import TradeTick
from pumatrader.model import TraderId
from pumatrader.model import Venue


class StrategyConfig:
    @property
    def log_commands(self) -> bool: ...
    @property
    def log_events(self) -> bool: ...
    @property
    def log_rejected_due_post_only_as_warning(self) -> bool: ...
    @property
    def manage_contingent_orders(self) -> bool: ...
    @property
    def manage_gtd_expiry(self) -> bool: ...
    @property
    def manage_stop(self) -> bool: ...
    @property
    def market_exit_interval_ms(self) -> int: ...
    @property
    def market_exit_max_attempts(self) -> int: ...
    @property
    def market_exit_reduce_only(self) -> bool: ...
    @property
    def market_exit_time_in_force(self) -> TimeInForce: ...
    @property
    def oms_type(self) -> OmsType | None: ...
    @property
    def order_id_tag(self) -> str | None: ...
    @property
    def strategy_id(self) -> StrategyId | None: ...
    @property
    def use_hyphens_in_client_order_ids(self) -> bool: ...
    @property
    def use_uuid_client_order_ids(self) -> bool: ...
    def __init__(self, *args: Any, **kwargs: Any) -> None: ...
    def __new__(
        cls,
        strategy_id: StrategyId | None = ...,
        order_id_tag: str | None = ...,
        oms_type: OmsType | None = ...,
        external_order_instrument_ids: Sequence[InstrumentId] | None = ...,
        manage_contingent_orders: bool = ...,
        manage_gtd_expiry: bool = ...,
        manage_stop: bool = ...,
        market_exit_interval_ms: int = ...,
        market_exit_max_attempts: int = ...,
        market_exit_time_in_force: TimeInForce = ...,
        market_exit_reduce_only: bool = ...,
        use_uuid_client_order_ids: bool = ...,
        use_hyphens_in_client_order_ids: bool = ...,
        log_events: bool = ...,
        log_commands: bool = ...,
        log_rejected_due_post_only_as_warning: bool = ...,
        **_kwargs: Any,
    ) -> Self: ...


class Strategy:
    @property
    def cache(self) -> Cache: ...
    @property
    def clock(self) -> Clock: ...
    @property
    def config(self) -> Any: ...
    @property
    def log(self) -> Logger: ...
    @property
    def order_factory(self) -> OrderFactory: ...
    @property
    def strategy_id(self) -> StrategyId: ...
    @property
    def trader_id(self) -> TraderId | None: ...
    def __init__(self, config: Any = ...) -> None: ...
    def __new__(cls, config: Any = ...) -> Self: ...
    def cancel_all_orders(
        self,
        instrument_id: InstrumentId,
        order_side: OrderSide | None = ...,
        client_id: ClientId | None = ...,
        strategy_only: bool = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def cancel_gtd_expiry(self, order: Order) -> None: ...
    def cancel_market_exit(self) -> None: ...
    def cancel_order(
        self,
        client_order_id: ClientOrderId,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def cancel_orders(
        self,
        client_order_ids: Sequence[ClientOrderId],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def close_all_positions(
        self,
        instrument_id: InstrumentId,
        position_side: PositionSide | None = ...,
        client_id: ClientId | None = ...,
        tags: Sequence[str] | None = ...,
        time_in_force: TimeInForce | None = ...,
        reduce_only: bool | None = ...,
        quote_quantity: bool | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def close_position(
        self,
        position: Position,
        client_id: ClientId | None = ...,
        tags: Sequence[str] | None = ...,
        time_in_force: TimeInForce | None = ...,
        reduce_only: bool | None = ...,
        quote_quantity: bool | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def degrade(self) -> None: ...
    def dispose(self) -> None: ...
    def fault(self) -> None: ...
    def has_pending_requests(self) -> bool: ...
    def is_degraded(self) -> bool: ...
    def is_disposed(self) -> bool: ...
    def is_exiting(self) -> bool: ...
    def is_faulted(self) -> bool: ...
    def is_pending_request(self, request_id: str | UUID4) -> bool: ...
    def is_ready(self) -> bool: ...
    def is_running(self) -> bool: ...
    def is_stopped(self) -> bool: ...
    def load(self, state: dict[str, bytes]) -> None: ...
    def market_exit(self) -> None: ...
    def modify_order(
        self,
        client_order_id: ClientOrderId,
        quantity: Quantity | None = ...,
        price: Price | None = ...,
        trigger_price: Price | None = ...,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def modify_orders(
        self,
        updates: Sequence[tuple[ClientOrderId, Quantity | None, Price | None, Price | None]],
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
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
    def on_market_exit(self) -> None: ...
    def on_order_accepted(self, event: OrderAccepted) -> None: ...
    def on_order_cancel_denied(self, event: OrderCancelDenied) -> None: ...
    def on_order_cancel_rejected(self, event: OrderCancelRejected) -> None: ...
    def on_order_canceled(self, event: OrderCanceled) -> None: ...
    def on_order_denied(self, event: OrderDenied) -> None: ...
    def on_order_emulated(self, event: OrderEmulated) -> None: ...
    def on_order_event(self, event: OrderEvent) -> None: ...
    def on_order_expired(self, event: OrderExpired) -> None: ...
    def on_order_fill_voided(self, event: OrderFillVoided) -> None: ...
    def on_order_filled(self, event: OrderFilled) -> None: ...
    def on_order_initialized(self, event: OrderInitialized) -> None: ...
    def on_order_modify_denied(self, event: OrderModifyDenied) -> None: ...
    def on_order_modify_rejected(self, event: OrderModifyRejected) -> None: ...
    def on_order_pending_cancel(self, event: OrderPendingCancel) -> None: ...
    def on_order_pending_update(self, event: OrderPendingUpdate) -> None: ...
    def on_order_rejected(self, event: OrderRejected) -> None: ...
    def on_order_released(self, event: OrderReleased) -> None: ...
    def on_order_submitted(self, event: OrderSubmitted) -> None: ...
    def on_order_triggered(self, event: OrderTriggered) -> None: ...
    def on_order_updated(self, event: OrderUpdated) -> None: ...
    def on_position_changed(self, event: PositionChanged) -> None: ...
    def on_position_closed(self, event: PositionClosed) -> None: ...
    def on_position_event(self, event: PositionEvent) -> None: ...
    def on_position_opened(self, event: PositionOpened) -> None: ...
    def on_quote(self, quote: QuoteTick) -> None: ...
    def on_reset(self) -> None: ...
    def on_resume(self) -> None: ...
    def on_save(self) -> dict[str, bytes]: ...
    def on_start(self) -> None: ...
    def on_stop(self) -> None: ...
    def on_time_event(self, event: TimeEvent) -> None: ...
    def on_trade(self, trade: TradeTick) -> None: ...
    def pending_requests(self) -> set[str]: ...
    def post_market_exit(self) -> None: ...
    def query_account(
        self,
        account_id: AccountId,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def query_order(
        self,
        order: Order,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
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
    def submit_order(
        self,
        order: Order,
        position_id: PositionId | None = ...,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
    def submit_order_list(
        self,
        order_list: OrderList | Sequence[Order],
        position_id: PositionId | None = ...,
        client_id: ClientId | None = ...,
        params: Mapping[str, Any] | None = ...,
    ) -> None: ...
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
