# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Actors, and strategies that test timers, requests and saved state."""

import datetime

from pumatrader.common import DataActor
from pumatrader.common import DataActorConfig
from pumatrader.model import BarType
from pumatrader.model import InstrumentId
from pumatrader.model import Venue
from pumatrader.trading import Strategy

BTC = InstrumentId.from_str("BTC-PERPETUAL.DERIBIT")
BARS = BarType.from_str(f"{BTC}-1-MINUTE-LAST-EXTERNAL")


class Recorder(DataActor):
    """Logs every hook with the type of its argument."""

    def on_start(self):
        self.subscribe_quotes(BTC)
        self.subscribe_trades(BTC)
        self.subscribe_bars(BARS)
        self.subscribe_mark_prices(BTC)
        self.subscribe_index_prices(BTC)
        self.subscribe_funding_rates(BTC)
        self.subscribe_instruments(Venue("DERIBIT"))
        self.clock.set_timer("tick", datetime.timedelta(seconds=1))
        for request in (self.request_quotes, self.request_trades, self.request_funding_rates):
            request(BTC)
        self.request_bars(BARS)
        self.request_instrument(BTC)

    def on_stop(self):
        self.log.info("on_stop")


def _record(name):
    def hook(self, argument):
        items = argument if isinstance(argument, list) else [argument]
        self.log.info(f"{name} {type(argument).__name__} {type(items[0]).__name__}")
    return hook


for _name in ("on_time_event", "on_instrument", "on_quote", "on_trade", "on_bar", "on_mark_price",
              "on_index_price", "on_funding_rate", "on_historical_quotes", "on_historical_trades",
              "on_historical_bars", "on_historical_funding_rates"):
    setattr(Recorder, _name, _record(_name))


class SmallConfig(DataActorConfig):
    def __init__(self, size, **kwargs):
        self.size = size


class Configured(DataActor):
    def on_start(self):
        self.log.info(f"{self.config.size} {self.actor_id!r} {self.trader_id!r}")


class HasOrderHook(DataActor):
    def on_order_filled(self, event):
        pass

    def on_block(self, block):
        pass


class Responses(DataActor):
    """Logs what each answer holds."""

    def on_start(self):
        self.request_quotes(BTC, callback=self.ended)

    def on_data_response(self, response):
        self.log.info(
            f"{response!r} {response.client_id} {response.params} {response.start} {response.end} "
            f"{response.ts_init} {response.sub_correlation_id} "
            f"{None if response.data is None else len(response.data)}")

    def ended(self, request_id):
        self.log.info(f"ended {request_id} {self.has_pending_requests()}")


class Callbacks(DataActor):
    """A request with a callback and a group; ``mode`` chooses what goes wrong."""

    def __init__(self, mode=""):
        self.mode = mode

    def on_start(self):
        request_id = self.request_quotes(BTC, callback=self.ended)
        self.group = self.request_join([request_id], callback=self.group_ended)

    def on_historical_quotes(self, quotes):
        if self.mode == "payload":
            raise ValueError("bad payload")

    def on_data_response(self, response):
        self.log.info(f"response {response.correlation_id == self.group}")
        if self.mode == "reset":
            self.stop()
            self.reset()
        if self.mode == "hook":
            raise ValueError("bad hook")

    def ended(self, request_id):
        self.log.info(f"ended {self.is_pending_request(request_id)} {self.pending_requests()}")
        if self.mode == "callback":
            raise SystemExit("bad callback")
        if self.mode == "chain":
            self.mode = ""
            self.request_trades(BTC, callback=self.ended)

    def group_ended(self, request_id):
        self.log.info(f"group ended {request_id == self.group}")


class PayloadCallbacks(Callbacks):
    def __init__(self):
        super().__init__("payload")


class HookCallbacks(Callbacks):
    def __init__(self):
        super().__init__("hook")


class FailingCallbacks(Callbacks):
    def __init__(self):
        super().__init__("callback")


class ResetCallbacks(Callbacks):
    def __init__(self):
        super().__init__("reset")


class ChainedCallbacks(Callbacks):
    def __init__(self):
        super().__init__("chain")


class RefusedCallbacks(DataActor):
    """Requests that are refused send nothing, and leave no callback behind."""

    def on_start(self):
        past = datetime.datetime(2100, 1, 1, tzinfo=datetime.UTC)
        for call in (
            lambda: self.request_quotes(BTC, callback=42),
            lambda: self.request_quotes(BTC, past, callback=self.ended),
            lambda: self.request_quotes([], callback=self.ended),
            lambda: self.request_quotes("x", callback=self.ended),
            lambda: self.request_quotes(BTC, datetime.datetime(2020, 1, 1)),
            lambda: self.request_quotes(BTC, limit=-1),
            lambda: self.request_quotes(BTC, params={"invalid": object()}),
            lambda: self.request_join([], self.ended),
            lambda: self.request_join(["not an ID"], self.ended),
            lambda: self.request_join("text"),
        ):
            try:
                call()
            except Exception as e:
                self.log.info(f"{type(e).__name__}: {e}")
        self.request_trades(BTC)

    def ended(self, request_id):
        self.log.error("must not run")


class LateJoin(DataActor):
    def on_start(self):
        self.request_quotes(BTC, callback=self.ended)

    def ended(self, request_id):
        self.request_join([request_id], lambda group: self.log.info("group ended"))
        self.log.info("joined")


class Timers(Strategy):
    """Timer callbacks: one works, one fails, one exits."""

    def on_start(self):
        self.clock.set_timer("good", datetime.timedelta(seconds=1), callback=self.tick)
        self.clock.set_timer("bad", datetime.timedelta(seconds=1), callback=self.fail)
        self.clock.set_timer("exit", datetime.timedelta(seconds=1), callback=self.leave)
        self.clock.set_timer("plain", datetime.timedelta(seconds=1))

    def on_stop(self):
        pass

    def tick(self, event):
        self.log.info(f"{event.name} {event.ts_event} {self.clock.utc_now().isoformat()}")

    def fail(self, event):
        raise ValueError("bad timer")

    def leave(self, event):
        raise SystemExit(5)

    def on_time_event(self, event):
        self.log.info(f"hook {event.name}")


class ClockRules(Strategy):
    def on_start(self):
        clock = self.clock
        aware = datetime.datetime(2030, 1, 1, tzinfo=datetime.UTC)
        second = datetime.timedelta(seconds=1)
        for call in (
            lambda: clock.set_time_alert("a", datetime.datetime(2030, 1, 1)),
            lambda: clock.set_time_alert("a", datetime.datetime(1960, 1, 1, tzinfo=datetime.UTC)),
            lambda: clock.set_time_alert("", aware),
            lambda: clock.set_time_alert_ns("a", -5),
            lambda: clock.set_time_alert_ns("a", 1, allow_past=False),
            lambda: clock.set_time_alert("a", aware, callback=42),
            lambda: clock.set_timer("a", datetime.timedelta(0)),
            lambda: clock.set_timer("a", -second),
            lambda: clock.set_timer("a", "1s"),
            lambda: clock.set_timer_ns("a", 0),
            lambda: clock.set_timer("a", second, aware, aware - second),
            lambda: clock.set_timer_zoned("a", "1d", aware),
            lambda: clock.set_time(5),
        ):
            try:
                call()
                self.log.error("not refused")
            except Exception as e:
                self.log.info(f"{type(e).__name__}: {e}")
        offset = datetime.timezone(datetime.timedelta(hours=2))
        clock.set_time_alert("o", datetime.datetime(2030, 1, 1, 0, 0, 0, 1, tzinfo=offset))
        self.log.info(
            f"{clock.next_time_ns('o')} {clock.next_time_ns('zz')} {clock.timestamp_ns()} "
            f"{clock.timestamp_us()} {clock.timestamp_ms()} {clock.timestamp()} "
            f"{clock.utc_now()!r}")
        clock.cancel_timers()
        clock.cancel_timer("zz")
        self.log.info(f"left {clock.timer_names()} {clock.timer_count()}")


class Saved(Strategy):
    def on_save(self):
        return {"b": bytes(range(256)), "a": b"", "\u20ac": bytearray(b"x")}

    def on_load(self, state):
        self.log.info(f"{state}")


class BadSave(Strategy):
    def on_save(self):
        return {"a": "text"}


class FailingLoad(Strategy):
    def on_load(self, state):
        raise SystemExit("bad state")


class FailingHooks(Strategy):
    """Fails in every event hook."""


def _fail(name):
    def hook(self, *args):
        raise ValueError(f"from {name}")
    return hook


for _name in dir(Strategy):
    if _name.startswith("on_") and _name not in ("on_start", "on_save", "on_load"):
        setattr(FailingHooks, _name, _fail(_name))
FailingHooks.post_market_exit = _fail("post_market_exit")


class CommandErrors(Strategy):
    """Commands that the engine refuses."""

    def on_start(self):
        from pumatrader.model import ClientOrderId
        from pumatrader.model import OrderSide
        from pumatrader.model import Quantity
        from pumatrader.model import TimeInForce
        order = self.order_factory.market(BTC, OrderSide.BUY, Quantity.from_int(1))
        missing = ClientOrderId("O-MISSING")
        for call in (
            lambda: self.cancel_order(missing),
            lambda: self.cancel_orders([]),
            lambda: self.modify_order(missing, Quantity.from_int(1)),
            lambda: self.modify_orders([]),
            lambda: self.submit_order_list([]),
            lambda: self.submit_order_list([order, "x"]),
            lambda: self.close_all_positions(BTC, time_in_force=TimeInForce.GTD),
            lambda: self.submit_order(order, params={"x": object()}),
            lambda: self.start(),
            lambda: self.portfolio,
            lambda: self.subscribe_book_deltas(BTC, None),
            lambda: self.cache.order_book(BTC),
            lambda: self.order_factory.trailing_stop_market(),
        ):
            try:
                call()
                self.log.info("accepted")
            except Exception as e:
                self.log.info(f"{type(e).__name__}: {e}")
