# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/trading/src/python/strategy.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The base class of trading strategies, and its config."""

from pumatrader._actor import Component
from pumatrader._factory import OrderFactory
from pumatrader._factory import _tags
from pumatrader._java import Constant
from pumatrader._java import Wrapper
from pumatrader._java import call
from pumatrader._java import check_type
from pumatrader._java import java_class
from pumatrader._java import params_to_java
from pumatrader._java import to_java
from pumatrader._java import to_java_or_none
from pumatrader._java import to_unsigned
from pumatrader._orders import Order
from pumatrader._orders import Position
from pumatrader._types import AccountId
from pumatrader._types import ClientId
from pumatrader._types import ClientOrderId
from pumatrader._types import InstrumentId
from pumatrader._types import OmsType
from pumatrader._types import OrderSide
from pumatrader._types import PositionId
from pumatrader._types import PositionSide
from pumatrader._types import Price
from pumatrader._types import Quantity
from pumatrader._types import StrategyId
from pumatrader._types import TimeInForce
from pumatrader._unsupported import unsupported

_JCloseOptions = java_class("io.pumatrader.trading.CloseOptions")
_JOrderModification = java_class("io.pumatrader.trading.OrderModification")
_JStrategyConfig = java_class("io.pumatrader.trading.StrategyConfig")


class StrategyConfig(Wrapper):
    """A strategy's settings.

    A subclass adds its own settings in ``__init__`` and passes none of them to
    ``super().__init__()``. The settings below are read from the constructor's keyword arguments,
    so a subclass that takes ``**kwargs`` accepts them too.
    """

    def __new__(
        cls,
        strategy_id=None,
        order_id_tag=None,
        oms_type=None,
        external_order_instrument_ids=None,
        manage_contingent_orders=False,
        manage_gtd_expiry=False,
        manage_stop=False,
        market_exit_interval_ms=100,
        market_exit_max_attempts=100,
        market_exit_time_in_force=TimeInForce.GTC,
        market_exit_reduce_only=True,
        use_uuid_client_order_ids=False,
        use_hyphens_in_client_order_ids=True,
        log_events=True,
        log_commands=True,
        log_rejected_due_post_only_as_warning=True,
        **_kwargs,
    ):
        if external_order_instrument_ids is not None:
            raise NotImplementedError("external_order_instrument_ids is not supported yet")
        builder = _JStrategyConfig.builder()
        builder.strategyId(to_java_or_none(strategy_id, StrategyId))
        builder.orderIdTag(None if order_id_tag is None else check_type(order_id_tag, str))
        builder.omsType(to_java_or_none(oms_type, OmsType))
        builder.manageContingentOrders(check_type(manage_contingent_orders, bool))
        builder.manageGtdExpiry(check_type(manage_gtd_expiry, bool))
        builder.manageStop(check_type(manage_stop, bool))
        builder.marketExitIntervalMs(to_unsigned(market_exit_interval_ms, 63))
        builder.marketExitMaxAttempts(to_unsigned(market_exit_max_attempts, 63))
        builder.marketExitTimeInForce(to_java(market_exit_time_in_force, TimeInForce))
        builder.marketExitReduceOnly(check_type(market_exit_reduce_only, bool))
        builder.useUuidClientOrderIds(check_type(use_uuid_client_order_ids, bool))
        builder.useHyphensInClientOrderIds(check_type(use_hyphens_in_client_order_ids, bool))
        builder.logEvents(check_type(log_events, bool))
        builder.logCommands(check_type(log_commands, bool))
        builder.logRejectedDuePostOnlyAsWarning(
            check_type(log_rejected_due_post_only_as_warning, bool))
        return cls.from_java(call(builder.build))

    def __init__(self, *args, **kwargs):
        pass

    # A subclass stores its own settings as attributes.
    __setattr__ = object.__setattr__
    __delattr__ = object.__delattr__
    __str__ = object.__str__

    strategy_id = Constant("strategyId", StrategyId.from_java)
    order_id_tag = Constant("orderIdTag")
    oms_type = Constant("omsType", OmsType.from_java)
    manage_contingent_orders = Constant("manageContingentOrders")
    manage_gtd_expiry = Constant("manageGtdExpiry")
    manage_stop = Constant("manageStop")
    market_exit_interval_ms = Constant("marketExitIntervalMs")
    market_exit_max_attempts = Constant("marketExitMaxAttempts")
    market_exit_time_in_force = Constant("marketExitTimeInForce", TimeInForce.from_java)
    market_exit_reduce_only = Constant("marketExitReduceOnly")
    use_uuid_client_order_ids = Constant("useUuidClientOrderIds")
    use_hyphens_in_client_order_ids = Constant("useHyphensInClientOrderIds")
    log_events = Constant("logEvents")
    log_commands = Constant("logCommands")
    log_rejected_due_post_only_as_warning = Constant("logRejectedDuePostOnlyAsWarning")


def _java_config(config):
    """The engine's config. Another object than a StrategyConfig gives only its identity."""
    if isinstance(config, StrategyConfig):
        return config._java
    builder = _JStrategyConfig.builder()
    builder.strategyId(to_java_or_none(getattr(config, "strategy_id", None), StrategyId))
    tag = getattr(config, "order_id_tag", None)
    builder.orderIdTag(None if tag is None else check_type(tag, str))
    builder.logEvents(check_type(getattr(config, "log_events", True), bool))
    builder.logCommands(check_type(getattr(config, "log_commands", True), bool))
    return call(builder.build)


@unsupported({"external orders": ("set_external_order_instrument_ids",)})
class Strategy(Component):
    """The base class of a trading strategy.

    Override the ``on_*`` methods to react to events. They run on the engine's only thread, so
    they must never block. An error in one is logged and the run continues.

    The clock, the cache, the log, the order factory and the commands work once the engine has
    registered the strategy, which is after ``__init__`` and before ``on_start``.
    """

    _noun = "Strategy"
    _short_noun = "Strategy"

    @property
    def strategy_id(self):
        """The strategy's ID: the configured one, or its class name with the order ID tag."""
        java = self._java
        if java is not None:
            return StrategyId.from_java(java.strategyId())
        named = call(_java_config(self._config).named, type(self).__name__)
        return StrategyId.from_java(named.strategyId())

    @property
    def order_factory(self):
        """Builds this strategy's orders."""
        return OrderFactory.from_java(self._accessed("order_factory").factory())

    @property
    def portfolio(self):
        """Not supported yet: the engine has no portfolio."""
        raise NotImplementedError("portfolio is not supported yet: the engine has no portfolio")

    # -- Orders ----------------------------------------------------------------------------------

    def _command(self, method, *args, client_id=None, params=None):
        java = self._registered("before sending commands")
        call(getattr(java, method), *args, to_java_or_none(client_id, ClientId),
             params_to_java(params), error=RuntimeError)

    def submit_order(self, order, position_id=None, client_id=None, params=None):
        """Sends a new order to the risk engine."""
        self._registered("before submitting orders")
        self._command("submitOrder", to_java(order, Order),
                      to_java_or_none(position_id, PositionId), client_id=client_id, params=params)

    def submit_order_list(self, order_list, position_id=None, client_id=None, params=None):
        """Sends new orders together, such as a bracket. Takes a list of orders."""
        self._registered("before submitting orders")
        orders = getattr(order_list, "orders", order_list)
        self._command("submitOrderList", [to_java(order, Order) for order in orders],
                      to_java_or_none(position_id, PositionId), client_id=client_id, params=params)

    def modify_order(self, client_order_id, quantity=None, price=None, trigger_price=None,
                     client_id=None, params=None):
        """Changes an order's quantity or prices."""
        self._command(
            "modifyOrder", to_java(client_order_id, ClientOrderId),
            to_java_or_none(quantity, Quantity), to_java_or_none(price, Price),
            to_java_or_none(trigger_price, Price), client_id=client_id, params=params)

    def modify_orders(self, updates, client_id=None, params=None):
        """Changes several orders together.

        Each update is a tuple of the client order ID, the quantity, the price and the trigger
        price, where None means no change.
        """
        self._registered("before sending commands")
        changes = []
        for client_order_id, quantity, price, trigger_price in updates:
            changes.append(call(
                _JOrderModification, to_java(client_order_id, ClientOrderId),
                to_java_or_none(quantity, Quantity), to_java_or_none(price, Price),
                to_java_or_none(trigger_price, Price), error=RuntimeError))
        self._command("modifyOrders", changes, client_id=client_id, params=params)

    def cancel_order(self, client_order_id, client_id=None, params=None):
        """Cancels an order."""
        self._command("cancelOrder", to_java(client_order_id, ClientOrderId), client_id=client_id,
                      params=params)

    def cancel_orders(self, client_order_ids, client_id=None, params=None):
        """Cancels several orders together."""
        self._registered("before sending commands")
        self._command("cancelOrders", [to_java(item, ClientOrderId) for item in client_order_ids],
                      client_id=client_id, params=params)

    def cancel_all_orders(self, instrument_id, order_side=None, client_id=None, strategy_only=True,
                          params=None):
        """Cancels the open orders of an instrument: this strategy's, or every strategy's."""
        java = self._registered("before sending commands")
        call(java.cancelAllOrders, to_java(instrument_id, InstrumentId),
             to_java_or_none(order_side, OrderSide), to_java_or_none(client_id, ClientId),
             check_type(strategy_only, bool), params_to_java(params), error=RuntimeError)

    def cancel_gtd_expiry(self, order):
        """Stops the engine from canceling a GTD order when it expires."""
        java = self._registered("before sending commands")
        call(java.cancelGtdExpiry, to_java(order, Order).clientOrderId(), error=RuntimeError)

    def query_order(self, order, client_id=None, params=None):
        """Asks the venue for an order's state."""
        self._command("queryOrder", to_java(order, Order), client_id=client_id, params=params)

    def query_account(self, account_id, client_id=None, params=None):
        """Asks the venue for an account's state."""
        self._command("queryAccount", to_java(account_id, AccountId), client_id=client_id,
                      params=params)

    # -- Positions -------------------------------------------------------------------------------

    def close_position(self, position, client_id=None, tags=None, time_in_force=None,
                       reduce_only=None, quote_quantity=None, params=None):
        """Closes a position with a market order, which is reduce-only unless told otherwise."""
        java = self._registered("before sending commands")
        call(java.closePosition, to_java(position, Position),
             _close_options(client_id, tags, time_in_force, reduce_only, quote_quantity, params),
             error=RuntimeError)

    def close_all_positions(self, instrument_id, position_side=None, client_id=None, tags=None,
                            time_in_force=None, reduce_only=None, quote_quantity=None,
                            params=None):
        """Closes this strategy's open positions in an instrument, as ``close_position``."""
        java = self._registered("before sending commands")
        call(java.closeAllPositions, to_java(instrument_id, InstrumentId),
             to_java_or_none(position_side, PositionSide),
             _close_options(client_id, tags, time_in_force, reduce_only, quote_quantity, params),
             error=RuntimeError)

    def market_exit(self):
        """Cancels this strategy's orders and closes its positions. New orders are denied."""
        call(self._registered("before sending commands").marketExit, error=RuntimeError)

    def cancel_market_exit(self):
        """Ends a market exit early, without ``post_market_exit``."""
        call(self._registered("before sending commands").cancelMarketExit, error=RuntimeError)

    def is_exiting(self):
        """Whether a market exit is running."""
        return self._java is not None and self._java.isExiting()

    # -- Hooks -----------------------------------------------------------------------------------

    def on_market_exit(self):
        """Runs when a market exit starts."""

    def post_market_exit(self):
        """Runs when a market exit has ended."""

    def on_order_initialized(self, event):
        """Runs when an order was made."""

    def on_order_denied(self, event):
        """Runs when an order was refused by the engine."""

    def on_order_emulated(self, event):
        """Runs when an order is now held by the engine."""

    def on_order_released(self, event):
        """Runs when an order was released by the engine."""

    def on_order_submitted(self, event):
        """Runs when an order was sent to the venue."""

    def on_order_rejected(self, event):
        """Runs when an order was refused by the venue."""

    def on_order_accepted(self, event):
        """Runs when an order was accepted by the venue."""

    def on_order_canceled(self, event):
        """Runs when an order was canceled."""

    def on_order_expired(self, event):
        """Runs when an order expired."""

    def on_order_triggered(self, event):
        """Runs when an order reached its trigger."""

    def on_order_pending_update(self, event):
        """Runs when an order has a change on its way."""

    def on_order_pending_cancel(self, event):
        """Runs when an order has a cancel on its way."""

    def on_order_modify_denied(self, event):
        """Runs when an order had a change refused by the engine."""

    def on_order_modify_rejected(self, event):
        """Runs when an order had a change refused by the venue."""

    def on_order_cancel_denied(self, event):
        """Runs when an order had a cancel refused by the engine."""

    def on_order_cancel_rejected(self, event):
        """Runs when an order had a cancel refused by the venue."""

    def on_order_updated(self, event):
        """Runs when an order has new terms at the venue."""

    def on_order_filled(self, event):
        """Runs when an order was filled, in whole or in part."""

    def on_order_fill_voided(self, event):
        """Runs when an order lost a fill that the venue took back."""

    def on_order_event(self, event):
        """Receives every order event, after the hook for its kind."""

    def on_position_opened(self, event):
        """Runs when a position opens."""

    def on_position_changed(self, event):
        """Runs when a position grows or shrinks."""

    def on_position_closed(self, event):
        """Runs when a position closes."""

    def on_position_event(self, event):
        """Receives every position event, after the hook for its kind."""


def _close_options(client_id, tags, time_in_force, reduce_only, quote_quantity, params):
    return call(
        _JCloseOptions, to_java_or_none(client_id, ClientId), _tags(tags),
        to_java(TimeInForce.GTC if time_in_force is None else time_in_force, TimeInForce),
        True if reduce_only is None else check_type(reduce_only, bool),
        False if quote_quantity is None else check_type(quote_quantity, bool),
        params_to_java(params))
