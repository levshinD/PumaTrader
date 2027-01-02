# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/common/src/python/{actor,response}.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""What ``pumatrader.common.DataActor`` and ``pumatrader.trading.Strategy`` share."""

from pumatrader._cache import Cache
from pumatrader._calls import entry
from pumatrader._clock import Clock
from pumatrader._clock import check_callable
from pumatrader._clock import nanos_or_none
from pumatrader._instruments import instrument_from_java
from pumatrader._java import Constant
from pumatrader._java import Value
from pumatrader._java import call
from pumatrader._java import check_type
from pumatrader._java import java_class
from pumatrader._java import listed
from pumatrader._java import params_from_java
from pumatrader._java import params_to_java
from pumatrader._java import to_java
from pumatrader._java import to_java_or_none
from pumatrader._java import to_unsigned
from pumatrader._logging import ComponentState
from pumatrader._logging import Logger
from pumatrader._types import Bar
from pumatrader._types import BarType
from pumatrader._types import ClientId
from pumatrader._types import FundingRateUpdate
from pumatrader._types import InstrumentId
from pumatrader._types import QuoteTick
from pumatrader._types import TradeTick
from pumatrader._types import TraderId
from pumatrader._types import Venue
from pumatrader._unsupported import unsupported
from pumatrader.core import UUID4

_JUuid = java_class("io.pumatrader.core.UUID4")

_SUBSCRIPTIONS = "before managing subscriptions"
_REQUESTS = "before publishing, managing synthetics, or requesting data"

# Upstream's hooks that the engine does not call yet. A class that has one is refused, so that it
# never waits for an event that cannot come.
UNSUPPORTED_HOOKS = (
    "on_data", "on_signal", "on_queue_state", "on_socket_state", "on_book_deltas", "on_book_depth",
    "on_book", "on_instrument_status", "on_instrument_close", "on_option_greeks",
    "on_option_chain", "on_historical_data", "on_historical_book_deltas",
    "on_historical_book_depth", "on_historical_mark_prices", "on_historical_index_prices",
    "on_block", "on_pool", "on_pool_swap", "on_pool_liquidity_update", "on_pool_fee_collect",
    "on_pool_flash",
)

_KINDS = {
    "Instrument": ("Instrument", instrument_from_java),
    "Instruments": ("Instrument", listed(instrument_from_java)),
    "Quotes": ("QuoteTick", listed(QuoteTick.from_java)),
    "Trades": ("TradeTick", listed(TradeTick.from_java)),
    "FundingRates": ("FundingRateUpdate", listed(FundingRateUpdate.from_java)),
    "Bars": ("Bar", listed(Bar.from_java)),
}


class DataResponse(Value):
    """An answer to a request, or its end.

    ``kind`` and the properties after it are None when the answer has no data, as when a request
    failed or a group of requests ended.
    """

    correlation_id = Constant("correlationId", lambda java: java.toString())
    completed = Constant("completed")
    sub_correlation_id = Constant("subCorrelationId", lambda java: java.toString())
    failure_reason = Constant("failureReason")

    def _read(self, method):
        response = self._java.response()
        return None if response is None else getattr(response, method)()

    @property
    def kind(self):
        """The name of the type of the data, such as ``QuoteTick``."""
        kind = self._read("kind")
        return None if kind is None else _KINDS[kind][0]

    @property
    def data(self):
        """The data: an instrument, or a list."""
        kind = self._read("kind")
        return None if kind is None else _KINDS[kind][1](self._read("data"))

    @property
    def client_id(self):
        """The client that answered."""
        client_id = self._read("clientId")
        return None if client_id is None else ClientId.from_java(client_id)

    @property
    def params(self):
        """The request's params."""
        return params_from_java(self._read("params"))

    @property
    def start(self):
        """The start of the time that was asked for, in nanoseconds since 1970."""
        return self._read("start")

    @property
    def end(self):
        """The end of the time that was asked for, in nanoseconds since 1970."""
        return self._read("end")

    @property
    def ts_init(self):
        """When the answer was made, in nanoseconds since 1970."""
        return self._read("tsInit")

    def __repr__(self):
        return (f"DataResponse(correlation_id={self.correlation_id}, kind={self.kind}, "
                f"completed={self.completed}, failure_reason={self.failure_reason})")


@unsupported(
    {
        "order books": (
            "subscribe_book_deltas", "subscribe_book_depth", "subscribe_book_at_interval",
            "unsubscribe_book_deltas", "unsubscribe_book_depth", "unsubscribe_book_at_interval",
            "request_book_snapshot", "request_book_deltas", "request_book_depth"),
        "custom data": ("publish_data", "subscribe_data", "unsubscribe_data", "request_data"),
        "signals": ("publish_signal", "subscribe_signal", "unsubscribe_signal"),
        "synthetic instruments": ("add_synthetic", "update_synthetic"),
        "option greeks": ("subscribe_option_greeks", "unsubscribe_option_greeks",
                          "subscribe_option_chain", "unsubscribe_option_chain"),
        "instrument status data": (
            "subscribe_instrument_status", "unsubscribe_instrument_status",
            "subscribe_instrument_close", "unsubscribe_instrument_close"),
        "queue and socket states": (
            "subscribe_queue_state", "unsubscribe_queue_state", "subscribe_socket_state",
            "unsubscribe_socket_state", "reconnect_socket"),
        "message bus for Python": ("publish_message", "subscribe_topic", "unsubscribe_topic"),
        "indicators": (
            "indicators_initialized", "register_indicator_for_quotes",
            "register_indicator_for_trades", "register_indicator_for_bars"),
    })
class Component:
    """What strategies and actors share. Use ``Strategy`` or ``DataActor``."""

    # The engine's side, set when the strategy or actor is loaded.
    _java = None
    _config = None
    # How upstream's messages name it.
    _noun = None
    _short_noun = None

    def __new__(cls, config=None):
        component = object.__new__(cls)
        component._config = config
        return component

    def __init__(self, config=None):
        # __new__ has kept the config, for a subclass that does not pass it on.
        if config is not None:
            self._config = config

    def _registered(self, what, noun=None):
        java = self._java
        if java is None or not java.isRegistered():
            raise RuntimeError(f"{noun or self._noun} must be registered {what}")
        return java

    def _accessed(self, name):
        return self._registered(f"with a trader before accessing {name}", self._short_noun)

    @property
    def config(self):
        """The config that it was built with, or None."""
        return self._config

    @property
    def trader_id(self):
        """The trader's ID, or None before it is registered."""
        trader_id = None if self._java is None else self._java.trader()
        return None if trader_id is None else TraderId.from_java(trader_id)

    @property
    def clock(self):
        """The engine's time, and timers."""
        return Clock._of(self._accessed("clock"))

    @property
    def cache(self):
        """Market data, instruments, orders and positions."""
        return Cache.from_java(self._accessed("cache").engineCache())

    @property
    def log(self):
        """The logger."""
        return Logger.from_java(self._accessed("log").logger())

    # -- State -----------------------------------------------------------------------------------

    def state(self):
        """Its state."""
        java = self._java
        return (ComponentState.PRE_INITIALIZED if java is None
                else ComponentState.from_java(java.state()))

    def is_ready(self):
        """Whether it is registered and can start."""
        return self.state() is ComponentState.READY

    def is_running(self):
        """Whether it receives events."""
        return self.state() is ComponentState.RUNNING

    def is_stopped(self):
        """Whether it has stopped."""
        return self.state() is ComponentState.STOPPED

    def is_disposed(self):
        """Whether it has been disposed."""
        return self.state() is ComponentState.DISPOSED

    def is_degraded(self):
        """Whether it runs with reduced function."""
        return self.state() is ComponentState.DEGRADED

    def is_faulted(self):
        """Whether it has failed."""
        return self.state() is ComponentState.FAULTED

    def _change_state(self, name):
        if self._java is None:
            raise RuntimeError(f"Invalid state trigger PRE_INITIALIZED -> {name.upper()}")
        call(getattr(self._java, name), error=RuntimeError)

    def start(self):
        """Starts it. The engine does this."""
        self._change_state("start")

    def stop(self):
        """Stops it. A strategy with ``manage_stop`` does a market exit first."""
        self._change_state("stop")

    def resume(self):
        """Starts it again after a stop."""
        self._change_state("resume")

    def reset(self):
        """Puts it back to its first state, without subscriptions, timers and requests."""
        self._change_state("reset")

    def dispose(self):
        """Ends it. It cannot be used again."""
        self._change_state("dispose")

    def degrade(self):
        """Marks it as running with reduced function."""
        self._change_state("degrade")

    def fault(self):
        """Marks it as failed, which stops it."""
        self._change_state("fault")

    def shutdown_system(self, reason=None):
        """Asks the engine to shut down."""
        java = self._registered("with a trader before shutting down the system", self._short_noun)
        call(java.shutdownSystem, None if reason is None else check_type(reason, str),
             error=RuntimeError)

    def save(self):
        """The state to keep, from ``on_save``."""
        return saved_state(self.on_save())

    def load(self, state):
        """Gives a saved state to ``on_load``."""
        self.on_load(saved_state(state))

    # -- Subscriptions ---------------------------------------------------------------------------

    def _subscription(self, method, ids, id_type, client_id, params):
        java = self._registered(_SUBSCRIPTIONS)
        call(getattr(java, method), _java_ids(ids, id_type), to_java_or_none(client_id, ClientId),
             params_to_java(params))

    def subscribe_quotes(self, instrument_id, client_id=None, params=None):
        """Starts sending the quotes of one or more instruments to ``on_quote``."""
        self._subscription("subscribeQuotes", instrument_id, InstrumentId, client_id, params)

    def unsubscribe_quotes(self, instrument_id, client_id=None, params=None):
        """Stops sending the quotes of one or more instruments to ``on_quote``."""
        self._subscription("unsubscribeQuotes", instrument_id, InstrumentId, client_id, params)

    def subscribe_trades(self, instrument_id, client_id=None, params=None):
        """Starts sending the trades of one or more instruments to ``on_trade``."""
        self._subscription("subscribeTrades", instrument_id, InstrumentId, client_id, params)

    def unsubscribe_trades(self, instrument_id, client_id=None, params=None):
        """Stops sending the trades of one or more instruments to ``on_trade``."""
        self._subscription("unsubscribeTrades", instrument_id, InstrumentId, client_id, params)

    def subscribe_bars(self, bar_type, client_id=None, params=None):
        """Starts sending the bars of one or more types to ``on_bar``."""
        self._subscription("subscribeBars", bar_type, BarType, client_id, params)

    def unsubscribe_bars(self, bar_type, client_id=None, params=None):
        """Stops sending the bars of one or more types to ``on_bar``."""
        self._subscription("unsubscribeBars", bar_type, BarType, client_id, params)

    def subscribe_mark_prices(self, instrument_id, client_id=None, params=None):
        """Starts sending the mark prices of one or more instruments to ``on_mark_price``."""
        self._subscription("subscribeMarkPrices", instrument_id, InstrumentId, client_id, params)

    def unsubscribe_mark_prices(self, instrument_id, client_id=None, params=None):
        """Stops sending the mark prices of one or more instruments to ``on_mark_price``."""
        self._subscription("unsubscribeMarkPrices", instrument_id, InstrumentId, client_id, params)

    def subscribe_index_prices(self, instrument_id, client_id=None, params=None):
        """Starts sending the index prices of one or more instruments to ``on_index_price``."""
        self._subscription("subscribeIndexPrices", instrument_id, InstrumentId, client_id, params)

    def unsubscribe_index_prices(self, instrument_id, client_id=None, params=None):
        """Stops sending the index prices of one or more instruments to ``on_index_price``."""
        self._subscription("unsubscribeIndexPrices", instrument_id, InstrumentId, client_id, params)

    def subscribe_funding_rates(self, instrument_id, client_id=None, params=None):
        """Starts sending the funding rates of one or more instruments to ``on_funding_rate``."""
        self._subscription("subscribeFundingRates", instrument_id, InstrumentId, client_id, params)

    def unsubscribe_funding_rates(self, instrument_id, client_id=None, params=None):
        """Stops sending the funding rates of one or more instruments to ``on_funding_rate``."""
        self._subscription(
            "unsubscribeFundingRates", instrument_id, InstrumentId, client_id, params)

    def subscribe_instrument(self, instrument_id, client_id=None, params=None):
        """Starts sending the changes of one or more instruments to ``on_instrument``."""
        self._subscription("subscribeInstrument", instrument_id, InstrumentId, client_id, params)

    def unsubscribe_instrument(self, instrument_id, client_id=None, params=None):
        """Stops sending the changes of one or more instruments to ``on_instrument``."""
        self._subscription("unsubscribeInstrument", instrument_id, InstrumentId, client_id, params)

    def subscribe_instruments(self, venue, client_id=None, params=None):
        """Starts sending the changes of a venue's instruments to ``on_instrument``."""
        java = self._registered(_SUBSCRIPTIONS)
        call(java.subscribeInstruments, to_java(venue, Venue),
             to_java_or_none(client_id, ClientId), params_to_java(params))

    def unsubscribe_instruments(self, venue, client_id=None, params=None):
        """Stops sending the changes of a venue's instruments to ``on_instrument``."""
        java = self._registered(_SUBSCRIPTIONS)
        call(java.unsubscribeInstruments, to_java(venue, Venue),
             to_java_or_none(client_id, ClientId), params_to_java(params))

    # -- Requests --------------------------------------------------------------------------------
    #
    # A request returns its ID before or after its data arrives. ``start`` and ``end`` are
    # ``datetime`` with a time zone. ``callback`` is called with the ID once the request has ended,
    # after ``on_data_response`` and whether it failed or not.

    def _request(self, method, ids, window, client_id, params, callback):
        java = self._registered(_REQUESTS)
        args = (*ids, *window, to_java_or_none(client_id, ClientId), params_to_java(params))
        return self._with_callback(java, callback, getattr(java, method), *args)

    def _with_callback(self, java, callback, method, *args):
        if callback is None:
            return call(method, *args).toString()
        java.completeNextWith(entry(check_callable(callback), str))
        try:
            return call(method, *args).toString()
        finally:
            java.completeNextWith(None)

    def request_instrument(self, instrument_id, start=None, end=None, client_id=None, params=None,
                           callback=None):
        """Asks for one or more instruments, which ``on_instrument`` receives."""
        return self._request(
            "requestInstrument", (_java_ids(instrument_id, InstrumentId),),
            (nanos_or_none(start), nanos_or_none(end)), client_id, params, callback)

    def request_instruments(self, venue=None, start=None, end=None, client_id=None, params=None,
                            callback=None):
        """Asks for a venue's instruments, which ``on_instrument`` receives one by one."""
        return self._request(
            "requestInstruments", (to_java_or_none(venue, Venue),),
            (nanos_or_none(start), nanos_or_none(end)), client_id, params, callback)

    def request_quotes(self, instrument_id, start=None, end=None, limit=None, client_id=None,
                       params=None, callback=None):
        """Asks for past quotes, which ``on_historical_quotes`` receives. Returns the request ID."""
        return self._request(
            "requestQuotes", (_java_ids(instrument_id, InstrumentId),),
            (nanos_or_none(start), nanos_or_none(end), _limit(limit)), client_id, params, callback)

    def request_trades(self, instrument_id, start=None, end=None, limit=None, client_id=None,
                       params=None, callback=None):
        """Asks for past trades, which ``on_historical_trades`` receives. Returns the request ID."""
        return self._request(
            "requestTrades", (_java_ids(instrument_id, InstrumentId),),
            (nanos_or_none(start), nanos_or_none(end), _limit(limit)), client_id, params, callback)

    def request_funding_rates(self, instrument_id, start=None, end=None, limit=None, client_id=None,
                              params=None, callback=None):
        """Asks for past funding rates, which ``on_historical_funding_rates`` receives."""
        return self._request(
            "requestFundingRates", (_java_ids(instrument_id, InstrumentId),),
            (nanos_or_none(start), nanos_or_none(end), _limit(limit)), client_id, params, callback)

    def request_bars(self, bar_type, start=None, end=None, limit=None, client_id=None,
                     params=None, callback=None):
        """Asks for past bars, which ``on_historical_bars`` receives. Returns the request ID."""
        return self._request(
            "requestBars", (_java_ids(bar_type, BarType),),
            (nanos_or_none(start), nanos_or_none(end), _limit(limit)), client_id, params, callback)

    def request_join(self, request_ids, callback=None, request_id=None):
        """Groups requests. The group ends when all of them have, and returns its own ID."""
        java = self._registered(_REQUESTS)
        if isinstance(request_ids, str):
            raise TypeError("request_ids must be a list of request IDs, not one string")
        children = [_java_uuid(item) for item in request_ids]
        own = None if request_id is None else _java_uuid(request_id)
        return self._with_callback(java, callback, java.requestGroup, children, own)

    def is_pending_request(self, request_id):
        """Whether a request or a group has not ended."""
        java_id = _java_uuid(request_id)
        return self._java is not None and self._java.isPendingRequest(java_id)

    def has_pending_requests(self):
        """Whether any request or group has not ended."""
        return bool(self.pending_requests())

    def pending_requests(self):
        """The IDs of the requests and groups that have not ended."""
        java = self._java
        return set() if java is None else {item.toString() for item in java.pendingRequests()}

    # -- Hooks -----------------------------------------------------------------------------------

    def on_start(self):
        """Runs on a start. Subscribe to data here."""

    def on_stop(self):
        """Runs on a stop."""

    def on_resume(self):
        """Runs when it resumes after a stop."""

    def on_reset(self):
        """Runs on a reset. Clear your own state here."""

    def on_dispose(self):
        """Runs when it is disposed, after which it cannot be used."""

    def on_degrade(self):
        """Runs when it degrades."""

    def on_fault(self):
        """Runs when it fails."""

    def on_save(self):
        """Returns the state to keep for the next run: a dict of names to ``bytes``."""
        return {}

    def on_load(self, state):
        """Receives the state that ``on_save`` returned in an earlier run."""

    def on_time_event(self, event):
        """Receives the event of a timer that has no callback."""

    def on_instrument(self, instrument):
        """Receives an instrument."""

    def on_quote(self, quote):
        """Receives a quote."""

    def on_trade(self, trade):
        """Receives a trade."""

    def on_bar(self, bar):
        """Receives a bar."""

    def on_mark_price(self, mark_price):
        """Receives a mark price."""

    def on_index_price(self, index_price):
        """Receives an index price."""

    def on_funding_rate(self, funding_rate):
        """Receives a funding rate."""

    def on_historical_quotes(self, quotes):
        """Receives requested quotes."""

    def on_historical_trades(self, trades):
        """Receives requested trades."""

    def on_historical_bars(self, bars):
        """Receives requested bars."""

    def on_historical_funding_rates(self, funding_rates):
        """Receives requested funding rates."""

    def on_data_response(self, response):
        """Receives a ``DataResponse``, after the hook for its data."""


def saved_state(state):
    """A copy of a saved state, whose names and values are checked."""
    return {check_type(key, str):
            bytes(value if isinstance(value, bytearray) else check_type(value, bytes))
            for key, value in check_type(state, dict).items()}


def _java_ids(ids, id_type):
    """The Java argument for one ID or a sequence of IDs."""
    if isinstance(ids, id_type):
        return ids._java
    if isinstance(ids, (str, dict)) or not hasattr(ids, "__iter__"):
        check_type(ids, id_type)
    return [to_java(item, id_type) for item in ids]


def _java_uuid(value):
    return value._java if isinstance(value, UUID4) else call(_JUuid.parse, check_type(value, str))


def _limit(limit):
    # Zero means no limit, as upstream.
    return None if limit is None else to_unsigned(limit, 31) or None
