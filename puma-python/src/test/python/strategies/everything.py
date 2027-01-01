# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""A strategy that uses the whole API. ``EverythingStrategy.java`` is the same one in Java."""

import datetime

from pumatrader.model import AccountId
from pumatrader.model import BarType
from pumatrader.model import ClientId
from pumatrader.model import ContingencyType
from pumatrader.model import InstrumentId
from pumatrader.model import OrderSide
from pumatrader.model import PositionSide
from pumatrader.model import Price
from pumatrader.model import Quantity
from pumatrader.model import TimeInForce
from pumatrader.model import TriggerType
from pumatrader.model import Venue
from pumatrader.trading import Strategy

BTC = InstrumentId.from_str("BTC-PERPETUAL.DERIBIT")
ETH = InstrumentId.from_str("ETH-PERPETUAL.DERIBIT")
BARS = BarType.from_str(f"{BTC}-1-MINUTE-LAST-EXTERNAL")
CLIENT = ClientId("DERIBIT")
DERIBIT = Venue("DERIBIT")
PARAMS = {"depth": 5, "fast": True, "name": "x"}


def micros(count):
    return datetime.datetime(1970, 1, 1, 0, 0, 0, count, tzinfo=datetime.UTC)


def texts(values):
    return "[" + ", ".join(str(value) for value in values) + "]"


class EverythingStrategy(Strategy):

    def __init__(self, config=None):
        self.orders = []
        self.step = 0

    def say(self, text):
        self.log.info(text)

    def on_start(self):
        self.subscribe_quotes(BTC)
        self.subscribe_trades([BTC, ETH], CLIENT, PARAMS)
        self.subscribe_bars(BARS)
        self.subscribe_mark_prices(BTC)
        self.subscribe_index_prices(BTC)
        self.subscribe_funding_rates(BTC)
        self.subscribe_instrument(BTC)
        self.subscribe_instruments(DERIBIT)
        self.clock.set_timer("beat", datetime.timedelta(seconds=1))
        self.clock.set_timer_ns("own", 1_500_000_000, stop_time_ns=4_000_000_000,
                                callback=self.on_own_timer, fire_immediately=True)
        self.clock.set_time_alert_ns("once", 2_500_000_000, lambda event: self.say("once"), False)
        self.say(",".join(sorted(self.clock.timer_names()))
                 + f" {self.clock.next_time_ns('beat')} {self.clock.timer_count()}")
        self.request()

    def on_own_timer(self, event):
        self.say(f"own {event.ts_event} {event.event_id}")

    def request(self):
        quotes = self.request_quotes(BTC, micros(1), micros(2), 10, CLIENT, PARAMS, self.ended)
        trades = self.request_trades([BTC, ETH], client_id=CLIENT, limit=0)
        self.request_bars(BARS)
        self.request_funding_rates(BTC)
        self.request_instrument(BTC)
        self.request_instruments(DERIBIT)
        group = self.request_join([quotes, trades], self.ended)
        self.say(f"requested {quotes} {group} {len(self.pending_requests())}")

    def ended(self, request_id):
        self.say(f"ended {request_id} {str(self.is_pending_request(request_id)).lower()}")

    def on_quote(self, quote):
        self.say(f"quote {quote}")
        self.step += 1
        getattr(self, f"step_{self.step}", self.summary)()

    def step_1(self):
        self.send(self.order_factory.market(
            BTC, OrderSide.BUY, Quantity.from_str("100"), tags=["a", "b"]))

    def step_2(self):
        self.send(self.order_factory.limit(
            BTC, OrderSide.BUY, Quantity.from_str("50"), Price.from_str("59000.0"),
            post_only=True, display_qty=Quantity.from_str("10"), time_in_force=TimeInForce.GTD,
            expire_time=3_600_000_000_000))

    def step_3(self):
        self.modify_order(self.orders[1].client_order_id, Quantity.from_str("60"),
                          Price.from_str("59000.5"), client_id=CLIENT, params=PARAMS)

    def step_4(self):
        self.send(self.order_factory.stop_market(
            BTC, OrderSide.SELL, Quantity.from_str("20"), Price.from_str("58000.0"),
            trigger_type=TriggerType.MARK_PRICE, reduce_only=True))
        self.send(self.order_factory.stop_limit(
            BTC, OrderSide.SELL, Quantity.from_str("20"), Price.from_str("57000.0"),
            Price.from_str("57500.0")))

    def step_5(self):
        self.modify_orders([
            (self.orders[2].client_order_id, Quantity.from_str("30"), None, None),
            (self.orders[3].client_order_id, None, Price.from_str("57001.0"),
             Price.from_str("57501.0")),
        ])

    def step_6(self):
        bracket = self.order_factory.bracket(
            BTC, OrderSide.BUY, Quantity.from_str("40"), contingency_type=ContingencyType.OCO,
            tp_price=Price.from_str("65000.0"), sl_trigger_price=Price.from_str("55000.0"),
            entry_tags=["entry"])
        self.submit_order_list(bracket, params=PARAMS)
        self.orders.extend(bracket)

    def step_7(self):
        self.cancel_order(self.orders[1].client_order_id, params=PARAMS)
        self.cancel_orders([order.client_order_id for order in self.orders[2:4]])

    def step_8(self):
        self.query_order(self.orders[0], CLIENT)
        self.query_account(AccountId("DERIBIT-001"), params=PARAMS)
        self.cancel_all_orders(BTC, OrderSide.SELL)
        self.cancel_all_orders(BTC, client_id=CLIENT, strategy_only=False, params=PARAMS)

    def step_9(self):
        position = self.cache.positions_open()[0]
        self.say(f"open {position} {position.unrealized_pnl(Price.from_str('61000.0'))} "
                 f"{position.avg_px_open} {texts(position.commissions())}")
        self.close_position(position, tags=["close"], time_in_force=TimeInForce.IOC)

    def step_10(self):
        self.send(self.order_factory.market(BTC, OrderSide.SELL, Quantity.from_str("30")))
        self.close_all_positions(BTC, PositionSide.SHORT)

    def step_11(self):
        self.send(self.order_factory.market(BTC, OrderSide.BUY, Quantity.from_str("70")))
        self.send(self.order_factory.limit(
            BTC, OrderSide.BUY, Quantity.from_str("10"), Price.from_str("50000.0")))
        self.market_exit()
        self.say(f"exiting {str(self.is_exiting()).lower()}")

    def send(self, order):
        self.orders.append(order)
        self.submit_order(order)
        self.say(f"sent {order.client_order_id} {order.status} {order.filled_qty}")

    def summary(self):
        for order in self.orders:
            self.say(str(order))
            linked = order.linked_order_ids
            self.say(f"{order.status} {order.avg_px} {order.event_count} {order.ts_last} "
                     f"{order.venue_order_id} {order.order_list_id} "
                     f"{None if linked is None else texts(linked)}")
        cache = self.cache
        self.say(f"{cache.orders_total_count()} {cache.orders_open_count()} "
                 f"{cache.orders_closed_count(side=OrderSide.SELL)} "
                 f"{cache.positions_closed_count()} {texts(cache.position_ids())} "
                 f"{texts(cache.strategy_ids())}")

    def on_trade(self, trade):
        self.say(f"trade {trade}")

    def on_bar(self, bar):
        self.say(f"bar {bar}")

    def on_mark_price(self, mark_price):
        self.say(f"mark {mark_price}")

    def on_index_price(self, index_price):
        self.say(f"index {index_price}")

    def on_funding_rate(self, funding_rate):
        self.say(f"funding {funding_rate}")

    def on_instrument(self, instrument):
        self.say(f"instrument {instrument.id} {instrument.price_increment}")

    def on_time_event(self, event):
        self.say(f"time {event.name} {event.ts_event} {event.event_id}")

    def on_historical_quotes(self, quotes):
        self.say(f"past {texts(quotes)}")

    def on_data_response(self, response):
        self.say(f"response {response.correlation_id} {str(response.completed).lower()} "
                 f"{response.failure_reason}")

    def on_market_exit(self):
        self.say("exit starts")

    def post_market_exit(self):
        self.say("exit ends")

    def on_order_initialized(self, event):
        self.say(f"initialized {event}")

    def on_order_submitted(self, event):
        self.say(f"submitted {event}")

    def on_order_accepted(self, event):
        self.say(f"accepted {event}")

    def on_order_updated(self, event):
        self.say(f"updated {event} {event.quantity}")

    def on_order_canceled(self, event):
        self.say(f"canceled {event}")

    def on_order_filled(self, event):
        self.say(f"filled {event} {event.last_qty} {event.last_px} {event.commission}")

    def on_order_event(self, event):
        self.say(f"any order {type(event).__name__}")

    def on_position_opened(self, event):
        self.say(f"opened {event.position_id} {event.signed_qty} {event.avg_px_open}")

    def on_position_changed(self, event):
        self.say(f"changed {event.position_id} {event.signed_qty} {event.peak_quantity} "
                 f"{event.unrealized_pnl}")

    def on_position_closed(self, event):
        self.say(f"closed {event.position_id} {event.realized_pnl} {event.duration}")

    def on_position_event(self, event):
        self.say(f"any position {type(event).__name__}")

    def on_stop(self):
        self.unsubscribe_quotes(BTC)
        self.unsubscribe_trades([BTC, ETH], CLIENT, PARAMS)
        self.unsubscribe_bars(BARS)
        self.unsubscribe_mark_prices(BTC)
        self.unsubscribe_index_prices(BTC)
        self.unsubscribe_funding_rates(BTC)
        self.unsubscribe_instrument(BTC)
        self.unsubscribe_instruments(DERIBIT)
        self.clock.cancel_timer("beat")
        self.shutdown_system("done")
        self.say(f"timers {self.clock.timer_count()}")
