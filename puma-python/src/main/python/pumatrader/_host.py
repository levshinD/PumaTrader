# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The engine's entry points. ``PythonHost`` and ``PythonStrategy`` call them.

They return a failure instead of raising it, because Jep ends the whole process when a
``SystemExit`` reaches it.
"""

import importlib
import importlib.util
import itertools
import linecache
import os
import sys
import traceback
from decimal import Decimal

from pumatrader import model
from pumatrader._java import JavaError
from pumatrader._java import Wrapper
from pumatrader._java import decimal_from_java
from pumatrader._java import java_class
from pumatrader.trading import Strategy
from pumatrader.trading import StrategyConfig
from pumatrader.trading import _java_config

_JDecimal = java_class("io.pumatrader.core.Decimal")
_JError = java_class("java.lang.Error")
_JFailure = java_class("io.pumatrader.python.PythonFailure")
_JHook = java_class("io.pumatrader.python.PythonHook")
_JList = java_class("java.util.List")
_JStrategy = java_class("io.pumatrader.python.PythonStrategy")

# Upstream's hooks that the engine does not call yet. A strategy that overrides one is refused, so
# that it never waits for an event that cannot come.
UNSUPPORTED_HOOKS = (
    "on_save", "on_load", "on_time_event", "on_data", "on_signal", "on_queue_state",
    "on_socket_state", "on_instrument", "on_trade", "on_bar", "on_book_deltas", "on_book_depth",
    "on_book", "on_mark_price", "on_index_price", "on_funding_rate", "on_instrument_status",
    "on_instrument_close", "on_option_greeks", "on_option_chain", "on_market_exit",
    "post_market_exit", "on_order_initialized", "on_order_event", "on_order_denied",
    "on_order_emulated", "on_order_released", "on_order_submitted", "on_order_rejected",
    "on_order_accepted", "on_order_expired", "on_order_triggered", "on_order_pending_update",
    "on_order_pending_cancel", "on_order_modify_denied", "on_order_modify_rejected",
    "on_order_cancel_denied", "on_order_cancel_rejected", "on_order_updated", "on_order_canceled",
    "on_order_filled", "on_order_fill_voided", "on_position_opened", "on_position_event",
    "on_position_changed", "on_position_closed", "on_data_response", "on_historical_data",
    "on_historical_book_deltas", "on_historical_book_depth", "on_historical_quotes",
    "on_historical_trades", "on_historical_funding_rates", "on_historical_bars",
    "on_historical_mark_prices", "on_historical_index_prices",
)

# How a hook's argument becomes a Python object.
_ARGUMENTS = {"on_quote": model.QuoteTick.from_java}

_module_numbers = itertools.count(1)
_loaded_modules = []
_directories = []


def _failure(error):
    """The Java value for an error that Python code raised."""
    cause = error
    seen = set()
    while cause is not None and id(cause) not in seen:
        if isinstance(cause, JavaError):
            return _JFailure(str(cause), cause.throwable)
        # An Error from a call that did not go through ``_java.call``, such as a property read.
        if cause.args and isinstance(cause.args[0], _JError):
            return _JFailure(str(cause), cause.args[0])
        seen.add(id(cause))
        cause = cause.__cause__ or cause.__context__
    summary = traceback.format_exception_only(error)[-1].strip()
    # The first frame is this module's own.
    frames = error.__traceback__.tb_next if error.__traceback__ else None
    details = "".join(traceback.format_exception(type(error), error, frames)).rstrip()
    text = f"{summary}\n{details}"
    return _JFailure(text.encode("utf-8", "backslashreplace").decode("utf-8"), None)


def _entry(method, argument):
    if argument is None:
        def entry():
            try:
                method()
            except BaseException as e:
                return _failure(e)
            return None
    else:
        def entry(java):
            try:
                method(argument(java))
            except BaseException as e:
                return _failure(e)
            return None
    return entry


def load(path, strategy_class, config_class, config):
    """Loads a strategy from a file and returns its Java side, or a failure."""
    try:
        return _load(path, strategy_class, config_class, config)
    except BaseException as e:
        return _failure(e)


def _load(path, strategy_class, config_class, config):
    module = _import(path)
    cls = _member(module, strategy_class, Strategy)
    if config_class is None:
        strategy = cls()
    else:
        arguments = {key: _config_value(config.get(key)) for key in config}
        strategy = cls(_member(module, config_class, object)(**arguments))
    return _attach(strategy)


def _import(path):
    if not os.path.isfile(path):
        raise FileNotFoundError(f"No such strategy file: {path}")
    directory = os.path.dirname(path)
    if directory not in sys.path:
        # Last, so that a strategy's helpers cannot hide an installed package.
        sys.path.append(directory)
        _directories.append(directory)
    importlib.invalidate_caches()
    stem = os.path.splitext(os.path.basename(path))[0]
    name = f"_strategy_{next(_module_numbers)}_{stem}"
    spec = importlib.util.spec_from_file_location(name, path)
    if spec is None:
        raise ImportError(f"Not a Python source file: {path}")
    module = importlib.util.module_from_spec(spec)
    # Dataclasses and pickle look a class's module up by name.
    sys.modules[name] = module
    _loaded_modules.append(name)
    spec.loader.exec_module(module)
    return module


def _member(module, name, base):
    member = getattr(module, name, None)
    if member is None:
        raise AttributeError(f"{module.__file__} has no class {name}")
    if not isinstance(member, type) or not issubclass(member, base):
        raise TypeError(f"{name} in {module.__file__} is not a {base.__name__} class")
    return member


def _config_value(value):
    if value is None or isinstance(value, (bool, int, float, str)):
        return value
    if isinstance(value, _JDecimal):
        return decimal_from_java(value)
    if isinstance(value, _JList):
        return [_config_value(item) for item in value]
    java_name = value.getClass().java_name
    wrapper = getattr(model, java_name.rpartition(".")[2], None)
    if isinstance(wrapper, type) and issubclass(wrapper, Wrapper):
        return wrapper.from_java(value)
    raise TypeError(f"Unsupported config value of type {java_name}")


def _attach(strategy):
    """Builds the Java side of a strategy and connects the hooks that its class overrides."""
    cls = type(strategy)
    unsupported = [name for name in UNSUPPORTED_HOOKS if hasattr(strategy, name)]
    if unsupported:
        raise NotImplementedError(
            f"{cls.__name__} overrides hooks that are not supported yet: "
            + ", ".join(unsupported))
    java = _JStrategy(_java_config(strategy.config).named(cls.__name__))
    for hook in _JHook.values():
        name = hook.pythonName()
        method = getattr(strategy, name)
        if getattr(method, "__func__", method) is not getattr(Strategy, name):
            argument = _ARGUMENTS[name] if hook.takesArgument() else None
            java.bind(hook, _entry(method, argument))
    strategy._java = java
    return java


def unload():
    """Forgets the loaded strategy files and the modules they imported from their directories."""
    roots = tuple(os.path.join(directory, "") for directory in _directories)
    for name, module in list(sys.modules.items()):
        file = getattr(module, "__file__", None)
        if name in _loaded_modules or (roots and file and file.startswith(roots)):
            del sys.modules[name]
    for directory in _directories:
        if directory in sys.path:
            sys.path.remove(directory)
    _loaded_modules.clear()
    _directories.clear()
    linecache.clearcache()
