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

from pumatrader import common
from pumatrader import core
from pumatrader import model
from pumatrader._actor import UNSUPPORTED_HOOKS
from pumatrader._actor import saved_state
from pumatrader._calls import entry
from pumatrader._calls import failure
from pumatrader._events import event_from_java
from pumatrader._instruments import instrument_from_java
from pumatrader._java import Wrapper
from pumatrader._java import call
from pumatrader._java import decimal_from_java
from pumatrader._java import java_class
from pumatrader._java import listed
from pumatrader._java import to_java
from pumatrader.common import DataActor
from pumatrader.trading import Strategy
from pumatrader.trading import _java_config

_JActor = java_class("io.pumatrader.python.PythonActor")
_JActorConfig = java_class("io.pumatrader.common.actor.DataActorConfig")
_JDecimal = java_class("io.pumatrader.core.Decimal")
_JHook = java_class("io.pumatrader.python.PythonHook")
_JLinkedHashMap = java_class("java.util.LinkedHashMap")
_JList = java_class("java.util.List")
_JStrategy = java_class("io.pumatrader.python.PythonStrategy")


def _state_from_java(java):
    # A Java byte is signed.
    return {key: bytes(byte & 0xFF for byte in java.get(key)) for key in java}


def _state_to_java(state):
    java = _JLinkedHashMap()
    for key, value in saved_state(state).items():
        java.put(key, value)
    return java


# How a hook's argument becomes a Python object. The order and position events share a converter.
_ARGUMENTS = {
    "on_load": _state_from_java,
    "on_time_event": common.TimeEvent.from_java,
    "on_instrument": instrument_from_java,
    "on_quote": model.QuoteTick.from_java,
    "on_trade": model.TradeTick.from_java,
    "on_bar": model.Bar.from_java,
    "on_mark_price": model.MarkPriceUpdate.from_java,
    "on_index_price": model.IndexPriceUpdate.from_java,
    "on_funding_rate": model.FundingRateUpdate.from_java,
    "on_historical_quotes": listed(model.QuoteTick.from_java),
    "on_historical_trades": listed(model.TradeTick.from_java),
    "on_historical_bars": listed(model.Bar.from_java),
    "on_historical_funding_rates": listed(model.FundingRateUpdate.from_java),
    "on_data_response": common.DataResponse.from_java,
}

# The Python names of Java types that are called something else there.
_CONFIG_TYPES = {"ComponentId": model.ActorId, "UUID4": core.UUID4}

_module_numbers = itertools.count(1)
_loaded_modules = []
_directories = []


def load_strategy(path, class_name, config_class, config):
    """Loads a strategy from a file and returns its Java side, or a failure."""
    return _load(Strategy, _strategy_side, path, class_name, config_class, config)


def load_actor(path, class_name, config_class, config):
    """Loads an actor from a file and returns its Java side, or a failure."""
    return _load(DataActor, _actor_side, path, class_name, config_class, config)


def _load(base, java_side, path, class_name, config_class, config):
    try:
        module = _import(path)
        cls = _member(module, class_name, base)
        if config_class is None:
            component = cls()
        else:
            arguments = {key: _config_value(config.get(key)) for key in config}
            component = cls(_member(module, config_class, object)(**arguments))
        return _attach(base, component, java_side)
    except BaseException as e:
        return failure(e)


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
    name = java_name.rpartition(".")[2]
    wrapper = _CONFIG_TYPES.get(name) or getattr(model, name, None)
    if isinstance(wrapper, type) and issubclass(wrapper, Wrapper):
        return wrapper.from_java(value)
    raise TypeError(f"Unsupported config value of type {java_name}")


def _strategy_side(strategy):
    return _JStrategy(_java_config(strategy.config).named(type(strategy).__name__))


def _actor_side(actor):
    config = actor.config
    return _JActor(call(
        _JActorConfig, to_java(actor.actor_id, model.ActorId),
        getattr(config, "log_events", True), getattr(config, "log_commands", True)))


def _attach(base, component, java_side):
    """Builds the Java side of a component and connects the hooks that its class overrides."""
    cls = type(component)
    hooks = {hook.pythonName(): hook for hook in _JHook.values()}
    refused = [name for name in (*UNSUPPORTED_HOOKS, *hooks)
               if not hasattr(base, name) and hasattr(component, name)]
    if refused:
        raise NotImplementedError(
            f"{cls.__name__} overrides hooks that the engine does not call on a {base.__name__}: "
            + ", ".join(refused))
    java = java_side(component)
    for name, hook in hooks.items():
        if not hasattr(base, name):
            continue
        method = getattr(component, name)
        if getattr(method, "__func__", method) is getattr(base, name):
            continue
        argument = _ARGUMENTS.get(name, event_from_java) if hook.takesArgument() else None
        java.bind(hook, entry(method, argument, _state_to_java if name == "on_save" else None))
    component._java = java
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
