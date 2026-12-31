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

from pumatrader._java import Wrapper
from pumatrader._java import Constant
from pumatrader._java import call
from pumatrader._java import check_type
from pumatrader._java import java_class
from pumatrader._java import params_to_java
from pumatrader._java import to_java
from pumatrader._java import to_java_or_none
from pumatrader._java import to_unsigned
from pumatrader.common import ComponentState
from pumatrader.common import Logger
from pumatrader.common import OrderFactory
from pumatrader.model import ClientId
from pumatrader.model import InstrumentId
from pumatrader.model import OmsType
from pumatrader.model import PositionId
from pumatrader.model import StrategyId
from pumatrader.model import TimeInForce
from pumatrader.model import TraderId
from pumatrader.model import _Order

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


class Strategy:
    """The base class of a trading strategy.

    Override the ``on_*`` methods to react to events. They run on the engine's only thread, so
    they must never block. An error in one is logged and the run continues.

    The clock, the order factory and the commands work once the engine has registered the
    strategy, which is after ``__init__`` and before ``on_start``.
    """

    # The engine's side of the strategy, set when it is loaded.
    _java = None
    _config = None

    def __new__(cls, config=None):
        strategy = object.__new__(cls)
        strategy._config = config
        return strategy

    def __init__(self, config=None):
        # __new__ has kept the config, for a subclass that does not pass it on.
        if config is not None:
            self._config = config

    def _registered(self, what):
        java = self._java
        if java is None or not java.isRegistered():
            raise RuntimeError(f"Strategy must be registered {what}")
        return java

    @property
    def config(self):
        """The config that the strategy was built with, or None."""
        return self._config

    @property
    def strategy_id(self):
        """The strategy's ID: the configured one, or its class name with the order ID tag."""
        java = self._java
        if java is not None:
            return StrategyId.from_java(java.strategyId())
        named = call(_java_config(self._config).named, type(self).__name__)
        return StrategyId.from_java(named.strategyId())

    @property
    def trader_id(self):
        """The trader's ID, or None before the strategy is registered."""
        trader_id = None if self._java is None else self._java.trader()
        return None if trader_id is None else TraderId.from_java(trader_id)

    @property
    def order_factory(self):
        """Builds this strategy's orders."""
        return OrderFactory.from_java(
            self._registered("with a trader before accessing order_factory").factory())

    @property
    def log(self):
        """The strategy's logger."""
        return Logger.from_java(
            self._registered("with a trader before accessing log").logger())

    # -- State -----------------------------------------------------------------------------------

    def state(self):
        """The strategy's state."""
        java = self._java
        return (ComponentState.PRE_INITIALIZED if java is None
                else ComponentState.from_java(java.state()))

    def is_ready(self):
        """Whether the strategy is registered and can start."""
        return self.state() is ComponentState.READY

    def is_running(self):
        """Whether the strategy receives events."""
        return self.state() is ComponentState.RUNNING

    def is_stopped(self):
        """Whether the strategy has stopped."""
        return self.state() is ComponentState.STOPPED

    def is_disposed(self):
        """Whether the strategy has been disposed."""
        return self.state() is ComponentState.DISPOSED

    def is_degraded(self):
        """Whether the strategy runs with reduced function."""
        return self.state() is ComponentState.DEGRADED

    def is_faulted(self):
        """Whether the strategy has failed."""
        return self.state() is ComponentState.FAULTED

    # -- Commands --------------------------------------------------------------------------------

    def stop(self):
        """Stops the strategy. With ``manage_stop``, a market exit runs first."""
        call(self._registered("before it can stop").stop, error=RuntimeError)

    def subscribe_quotes(self, instrument_id, client_id=None, params=None):
        """Starts sending an instrument's quotes to ``on_quote``."""
        java = self._registered("before managing subscriptions")
        call(java.subscribeQuotes, to_java(instrument_id, InstrumentId),
             to_java_or_none(client_id, ClientId), params_to_java(params))

    def unsubscribe_quotes(self, instrument_id, client_id=None, params=None):
        """Stops sending an instrument's quotes to ``on_quote``."""
        java = self._registered("before managing subscriptions")
        call(java.unsubscribeQuotes, to_java(instrument_id, InstrumentId),
             to_java_or_none(client_id, ClientId), params_to_java(params))

    def submit_order(self, order, position_id=None, client_id=None, params=None):
        """Sends a new order to the risk engine."""
        java = self._registered("before submitting orders")
        call(java.submitOrder, to_java(order, _Order), to_java_or_none(position_id, PositionId),
             to_java_or_none(client_id, ClientId), params_to_java(params), error=RuntimeError)

    # -- Hooks -----------------------------------------------------------------------------------

    def on_start(self):
        """Runs when the strategy starts. Subscribe to data here."""

    def on_stop(self):
        """Runs when the strategy stops."""

    def on_resume(self):
        """Runs when the strategy resumes after a stop."""

    def on_reset(self):
        """Runs when the strategy is reset. Clear its own state here."""

    def on_dispose(self):
        """Runs when the strategy is disposed, after which it cannot be used."""

    def on_degrade(self):
        """Runs when the strategy degrades."""

    def on_fault(self):
        """Runs when the strategy fails."""

    def on_quote(self, quote):
        """Receives a quote."""
