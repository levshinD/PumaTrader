# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/trading/src/python/strategy.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Upstream's strategy tests (``python/tests/unit/trading/test_trading.py``) that need no engine,
and tests of what this package adds. ``PythonPackageTest`` runs every ``test_*`` function."""

import copy
import inspect
import pickle
from decimal import Decimal

from pumatrader import _host
from pumatrader import _java
from pumatrader.common import ComponentState
from pumatrader.common import DataActor
from pumatrader.common import OrderFactory
from pumatrader.config import StrategyConfig as ConfigFromConfigModule
from pumatrader.model import AccountId
from pumatrader.model import ClientId
from pumatrader.model import Currency
from pumatrader.model import InstrumentId
from pumatrader.model import Money
from pumatrader.model import OmsType
from pumatrader.model import OrderSide
from pumatrader.model import Price
from pumatrader.model import Quantity
from pumatrader.model import QuoteTick
from pumatrader.model import StrategyId
from pumatrader.model import TimeInForce
from pumatrader.trading import Strategy
from pumatrader.trading import StrategyConfig


def raises(error, message, function, *args, **kwargs):
    try:
        function(*args, **kwargs)
    except error as e:
        assert message in str(e), f"{e!r} does not contain {message!r}"
        assert e.__context__ is None, f"{e!r} shows {e.__context__!r}"
        return
    raise AssertionError(f"{error.__name__} was not raised")


class Derived(Strategy):
    pass


class NonForwarding(Strategy):
    def __init__(self, config=None):
        pass


class PlainConfig:
    def __init__(self, strategy_id=None, order_id_tag=None):
        self.strategy_id = strategy_id
        self.order_id_tag = order_id_tag


def test_strategy_derives_default_id_from_runtime_class():
    assert Strategy().strategy_id == StrategyId("Strategy-000")
    assert Derived().strategy_id == StrategyId("Derived-000")
    assert Derived(StrategyConfig(order_id_tag="007")).strategy_id == StrategyId("Derived-007")
    configured = Derived(StrategyConfig(strategy_id=StrategyId("MINE-042")))
    assert configured.strategy_id == StrategyId("MINE-042")


def test_strategy_applies_identity_from_a_plain_config():
    assert Derived(PlainConfig(order_id_tag="042")).strategy_id == StrategyId("Derived-042")
    plain = Derived(PlainConfig(strategy_id=StrategyId("PLAIN-009")))
    assert plain.strategy_id == StrategyId("PLAIN-009")


def test_strategy_retains_configured_id_with_an_unset_order_id_tag():
    for tag in ("", "None"):
        config = StrategyConfig(strategy_id=StrategyId("MyStrategy-001"), order_id_tag=tag)
        assert Derived(config).strategy_id == StrategyId("MyStrategy-001")


def test_strategy_config_rejects_an_order_id_tag_with_a_separator():
    for tag in ("A-B", "XNAS-T01"):
        raises(ValueError, "`order_id_tag` cannot contain the '-' strategy ID separator, was "
               f"'{tag}'", StrategyConfig, order_id_tag=tag)


def test_strategy_default_construction():
    strategy = Strategy()
    assert strategy.trader_id is None
    assert strategy.config is None
    assert strategy.state() is ComponentState.PRE_INITIALIZED
    for query in ("is_ready", "is_running", "is_stopped", "is_disposed", "is_degraded",
                  "is_faulted"):
        assert getattr(strategy, query)() is False


def test_strategy_construction_with_config():
    config = StrategyConfig(strategy_id=StrategyId("S-001"))
    assert Derived(config).config is config
    assert NonForwarding(config).config is config
    assert NonForwarding(config).strategy_id == StrategyId("S-001")


def test_strategy_resources_require_registration():
    for name in ("clock", "cache", "order_factory", "log"):
        raises(RuntimeError, f"Strategy must be registered with a trader before accessing {name}",
               getattr, Strategy(), name)


def test_strategy_commands_require_registration():
    instrument_id = InstrumentId.from_str("AUD/USD.SIM")
    subscriptions = "Strategy must be registered before managing subscriptions"
    raises(RuntimeError, subscriptions, Strategy().subscribe_quotes, instrument_id)
    raises(RuntimeError, subscriptions, Strategy().unsubscribe_quotes, instrument_id)
    raises(RuntimeError, subscriptions, Strategy().subscribe_quotes, "not an ID")
    raises(RuntimeError, "Strategy must be registered", Strategy().submit_order, None)


def test_order_factory_does_not_expose_internal_count_setters():
    assert not hasattr(OrderFactory, "set_client_order_id_count")
    assert not hasattr(OrderFactory, "set_order_list_id_count")


def test_strategy_methods_expose_expected_signatures():
    expected = {
        "submit_order": ["self", "order", "position_id", "client_id", "params"],
        "subscribe_quotes": ["self", "instrument_id", "client_id", "params"],
        "unsubscribe_quotes": ["self", "instrument_id", "client_id", "params"],
        "on_start": ["self"],
        "on_quote": ["self", "quote"],
    }
    for name, parameters in expected.items():
        assert list(inspect.signature(getattr(Strategy, name)).parameters) == parameters


def test_every_hook_is_either_connected_or_refused():
    connected = {hook.pythonName() for hook in _host._JHook.values()}
    hooks = {name for name in dir(Strategy) if name.startswith("on_")} | {"post_market_exit"}
    assert connected == hooks
    assert connected.isdisjoint(_host.UNSUPPORTED_HOOKS)
    # Upstream's Strategy has 64 hooks. Its DataActor has 6 more, for blockchain data.
    assert len(connected) + len(_host.UNSUPPORTED_HOOKS) == 64 + 6


def test_actor_hooks_are_connected():
    shared = {hook.pythonName() for hook in _host._JHook.values() if not hook.strategyOnly()}
    assert shared == {name for name in dir(DataActor) if name.startswith("on_")}


def test_strategy_config_defaults():
    config = StrategyConfig()
    assert ConfigFromConfigModule is StrategyConfig
    assert config.strategy_id is None
    assert config.order_id_tag is None
    assert config.oms_type is None
    assert config.manage_contingent_orders is False
    assert config.manage_gtd_expiry is False
    assert config.manage_stop is False
    assert config.market_exit_interval_ms == 100
    assert config.market_exit_max_attempts == 100
    assert config.market_exit_time_in_force is TimeInForce.GTC
    assert config.market_exit_reduce_only is True
    assert config.use_uuid_client_order_ids is False
    assert config.use_hyphens_in_client_order_ids is True
    assert config.log_events is True
    assert config.log_commands is True
    assert config.log_rejected_due_post_only_as_warning is True


def test_strategy_config_with_explicit_values():
    config = StrategyConfig(
        strategy_id=StrategyId("S-001"), order_id_tag="002", oms_type=OmsType.HEDGING,
        manage_gtd_expiry=True, manage_stop=True, market_exit_interval_ms=250,
        market_exit_max_attempts=7, market_exit_time_in_force=TimeInForce.IOC,
        market_exit_reduce_only=False, use_uuid_client_order_ids=True,
        use_hyphens_in_client_order_ids=False, log_events=False, log_commands=False,
        log_rejected_due_post_only_as_warning=False)
    assert config.strategy_id == StrategyId("S-001")
    assert config.order_id_tag == "002"
    assert config.oms_type is OmsType.HEDGING
    assert config.manage_gtd_expiry is True
    assert config.manage_stop is True
    assert config.market_exit_interval_ms == 250
    assert config.market_exit_max_attempts == 7
    assert config.market_exit_time_in_force is TimeInForce.IOC
    assert config.market_exit_reduce_only is False
    assert config.use_uuid_client_order_ids is True
    assert config.use_hyphens_in_client_order_ids is False
    assert config.log_events is False
    assert config.log_commands is False
    assert config.log_rejected_due_post_only_as_warning is False


def test_strategy_config_checks_types():
    raises(TypeError, "'int' object is not an instance of 'bool'", StrategyConfig, manage_stop=1)
    raises(TypeError, "'str' object is not an instance of 'StrategyId'", StrategyConfig, "S-1")
    raises(OverflowError, "can't convert negative int", StrategyConfig,
           market_exit_interval_ms=-1)
    raises(ValueError, "invalid market_exit_interval_ms", StrategyConfig,
           market_exit_interval_ms=0)


def test_strategy_config_refuses_what_is_not_built_yet():
    raises(ValueError, "manage_contingent_orders", StrategyConfig, manage_contingent_orders=True)
    raises(NotImplementedError, "external_order_instrument_ids", StrategyConfig,
           external_order_instrument_ids=[])


def test_a_config_subclass_adds_settings_and_passes_the_engines_through():
    class Config(StrategyConfig):
        def __init__(self, *, size, **_kwargs):
            super().__init__()
            self.size = size

    config = Config(size=3, manage_stop=True)
    assert config.size == 3
    assert config.manage_stop is True


def test_values_are_read_only():
    for value in (Price.from_str("1.5"), StrategyId("S-001"), OrderSide.BUY):
        raises(AttributeError, "does not support setting", setattr, value, "precision", 3)
        raises(AttributeError, "does not support deleting", delattr, value, "value")


def test_values_survive_copy_and_pickle():
    usd = Currency.from_str("USD")
    price = Price.from_str("1.50")
    size = Quantity.from_str("2")
    instrument_id = InstrumentId.from_str("A.B")
    quote = QuoteTick(instrument_id, price, price, size, size, 1, 2)
    for value in (price, size, Money(1.5, usd), usd, OrderSide.SELL, instrument_id,
                  StrategyId("S-001"), quote):
        for duplicate in (copy.deepcopy(value), pickle.loads(pickle.dumps(value))):
            assert type(duplicate) is type(value)
            assert duplicate == value
            assert repr(duplicate) == repr(value)
            assert hash(duplicate) == hash(value)
    assert copy.deepcopy(OrderSide.SELL) is OrderSide.SELL


def test_raw_values_cross_exactly():
    for raw in (0, 1, -1, 999_999_999, 2**53 + 1, 9_223_372_036 * 10**9):
        assert Price.from_raw(raw, 9).raw == raw
        assert Price.from_raw(raw, 9).as_decimal() == Decimal(raw).scaleb(-9)
        assert Price.from_decimal(Decimal(raw).scaleb(-9)).raw == raw
    raises(OverflowError, "int too big to convert", Price.from_raw, 2**63, 9)
    raises(OverflowError, "can't convert negative int", Quantity.from_raw, -1, 0)
    raises(ValueError, "", Price.from_raw, 5, 2)


def test_values_work_as_keys():
    book = {Price.from_str("1.50"): "bid", OrderSide.BUY: "side", ClientId("X"): "client"}
    assert book[Price.from_str("1.5")] == "bid"
    assert book[OrderSide.BUY] == "side"
    assert ClientId("X") in book
    assert AccountId("X-1") not in book


def test_quote_fields_are_read_once():
    price = Price.from_str("1.50")
    size = Quantity.from_str("2")
    quote = QuoteTick(InstrumentId.from_str("A.B"), price, price, size, size, 1, 2)
    assert quote.bid_price is quote.bid_price
    assert (quote.ts_event, quote.ts_init) == (1, 2)


def test_params_become_engine_params():
    params = _java.params_to_java(
        {"n": None, "b": True, "i": 3, "f": 0.5, "s": "x", "l": [1, "a", None], "o": {"k": 1}})
    kinds = {key: type(params.get(key)).__name__.rpartition("$")[2] for key in params.keys()}
    assert kinds == {"n": "Null", "b": "Bool", "i": "Int", "f": "Real", "s": "Text",
                     "l": "Array", "o": "Obj"}, kinds
    assert params.getLong("i").getAsLong() == 3
    assert _java.params_to_java(None) is None
    raises(TypeError, "Unsupported params value", _java.params_to_java, {"x": object()})
    raises(TypeError, "is not an instance of 'str'", _java.params_to_java, {1: 2})


def test_everything_else_requires_registration():
    bad = {"invalid": object()}
    for component, noun, short in ((Strategy(), "Strategy", "Strategy"),
                                   (DataActor(), "DataActor", "Actor")):
        for name in ("clock", "cache", "log"):
            raises(RuntimeError, f"{short} must be registered with a trader before accessing {name}",
                   getattr, component, name)
        instrument_id = InstrumentId.from_str("AUD/USD.SIM")
        for name in ("subscribe_quotes", "unsubscribe_trades", "subscribe_funding_rates"):
            raises(RuntimeError, f"{noun} must be registered before managing subscriptions",
                   getattr(component, name), instrument_id, params=bad)
        for name in ("request_quotes", "request_instrument"):
            raises(RuntimeError, f"{noun} must be registered before publishing, managing "
                   "synthetics, or requesting data", getattr(component, name), instrument_id,
                   params=bad)
        raises(RuntimeError, f"{short} must be registered with a trader before shutting down the "
               "system", component.shutdown_system)
        for name in ("start", "stop", "resume", "reset", "dispose", "degrade", "fault"):
            raises(RuntimeError, f"Invalid state trigger PRE_INITIALIZED -> {name.upper()}",
                   getattr(component, name))
        assert component.state() == ComponentState.PRE_INITIALIZED
        assert component.pending_requests() == set()
        assert not component.is_running()
        assert not hasattr(component, "subscribe_order_fills")
