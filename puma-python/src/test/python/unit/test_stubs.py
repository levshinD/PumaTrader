# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""The type stubs describe the package as it is."""

import ast
import builtins
import datetime
import decimal
import importlib
import inspect
import pathlib

from jep import findClass

import pumatrader
from pumatrader._events import event_from_java
from pumatrader._instruments import instrument_from_java
from pumatrader.common import Cache
from pumatrader.model import AggregationSource
from pumatrader.model import OrderSide

MODULES = ("core", "model", "common", "trading", "config")
STUBS = {name: ast.parse((pathlib.Path(pumatrader.__file__).parent / f"{name}.pyi").read_text())
         for name in MODULES}
CLASSES = {node.name: node for tree in STUBS.values() for node in tree.body
           if isinstance(node, ast.ClassDef)}
TYPES = {"datetime": datetime.datetime, "timedelta": datetime.timedelta,
         "Decimal": decimal.Decimal}


def public(module):
    return {name: value for name, value in vars(module).items()
            if isinstance(value, type) and not name.startswith("_")
            and value.__module__ == module.__name__}


def members(node):
    """The members that a stub's class has or inherits."""
    found = {}
    for base in node.bases:
        found.update(members(CLASSES[base.id]))
    for item in node.body:
        if isinstance(item, ast.Expr):
            continue
        name = item.target.id if isinstance(item, ast.AnnAssign) else item.name
        found[name] = item
    return found


def decorators(item):
    return {decorator.id for decorator in getattr(item, "decorator_list", [])}


def is_unsupported(cls, name):
    raw = inspect.getattr_static(cls, name)
    return hasattr(raw, "unsupported") or name == "portfolio"


def arguments(item):
    """Each parameter of a stub's function, and whether it can be left out."""
    a = item.args
    positional = a.posonlyargs + a.args
    required = len(positional) - len(a.defaults)
    found = [(p.arg, i >= required) for i, p in enumerate(positional)]
    found += [(p.arg, default is not None)
              for p, default in zip(a.kwonlyargs, a.kw_defaults, strict=True)]
    return found + [(p.arg, True) for p in (a.vararg, a.kwarg) if p is not None]


def test_stubs_name_every_class():
    for name, tree in STUBS.items():
        module = importlib.import_module(f"pumatrader.{name}")
        stubbed = {node.name for node in tree.body if isinstance(node, ast.ClassDef)}
        assert stubbed == set(public(module)), name
    assert importlib.import_module("pumatrader.config").__all__ == ["StrategyConfig"]


def test_stubs_name_every_member():
    for module in MODULES:
        for name, cls in public(importlib.import_module(f"pumatrader.{module}")).items():
            stubbed = {n for n in members(CLASSES[name]) if not n.startswith("_")}
            actual = {n for n in dir(cls)
                      if not n.startswith("_") and n != "from_java" and not is_unsupported(cls, n)}
            if hasattr(cls, "_constants"):
                actual |= {"name", "value"}
            assert stubbed == actual, f"{name}: {stubbed ^ actual}"


def test_stubs_give_every_parameter():
    checked = 0
    for module in MODULES:
        for name, cls in public(importlib.import_module(f"pumatrader.{module}")).items():
            for member, item in members(CLASSES[name]).items():
                if not isinstance(item, ast.FunctionDef):
                    continue
                if "property" in decorators(item):
                    raw = inspect.getattr_static(cls, member, None)
                    assert not inspect.isfunction(raw), f"{name}.{member}"
                    continue
                if member.startswith("__") and member not in ("__new__", "__init__"):
                    assert hasattr(cls, member), f"{name}.{member}"
                    continue
                raw = inspect.getattr_static(cls, member)
                assert decorators(item) == {
                    kind.__name__ for kind in (classmethod, staticmethod)
                    if isinstance(raw, kind) and member != "__new__"}, f"{name}.{member}"
                function = getattr(raw, "__func__", raw)
                actual = [(p.name, p.default is not p.empty or p.kind in (
                               p.VAR_POSITIONAL, p.VAR_KEYWORD))
                          for p in inspect.signature(function).parameters.values()]
                assert arguments(item) == actual, f"{name}.{member}: {actual}"
                checked += 1
    assert checked > 500, checked


def matches(value, annotation):
    """Whether a value has the type that a stub gives it."""
    if isinstance(annotation, ast.BinOp):
        return matches(value, annotation.left) or matches(value, annotation.right)
    if isinstance(annotation, ast.Constant):
        return value is annotation.value
    if isinstance(annotation, ast.Subscript):
        of = annotation.slice
        if annotation.value.id == "list":
            return type(value) is list and all(matches(item, of) for item in value)
        if annotation.value.id == "tuple":
            return type(value) is tuple and all(map(matches, value, of.elts))
        assert annotation.value.id == "dict", ast.dump(annotation)
        return type(value) is dict and all(
            matches(k, of.elts[0]) and matches(v, of.elts[1]) for k, v in value.items())
    if annotation.id == "Any":
        return True
    expected = TYPES.get(annotation.id) or getattr(builtins, annotation.id, None)
    if expected is None:
        expected = next(getattr(module, annotation.id) for module in map(
            importlib.import_module, ("pumatrader.core", "pumatrader.model", "pumatrader.common"))
            if hasattr(module, annotation.id))
    return type(value) is expected if expected in (int, bool, str, float) else isinstance(
        value, expected)


def check_values(thing):
    for name, item in members(CLASSES[type(thing).__name__]).items():
        if name.startswith("_") or isinstance(item, ast.AnnAssign):
            continue
        if "property" in decorators(item):
            value = getattr(thing, name)
        elif arguments(item) == [("self", False)] and not decorators(item):
            value = getattr(thing, name)()
        else:
            continue
        assert matches(value, item.returns), (
            f"{type(thing).__name__}.{name} is {value!r}, not {ast.unparse(item.returns)}")


def test_values_have_the_types_in_the_stubs():
    stub = findClass("io.pumatrader.python.CacheStub")
    cache = Cache.from_java(stub.filled())
    for event in stub.events():
        check_values(event_from_java(event))
    for order in cache.orders():
        check_values(order)
        check_values(order.init_event)
    position = cache.positions()[0]
    instrument = cache.instruments()[0]
    quote = cache.quotes(instrument.id)[0]
    bar = cache.bars(cache.bar_types(AggregationSource.EXTERNAL)[0])[0]
    for thing in (
            position, instrument, quote, cache.trade(instrument.id), bar, bar.bar_type,
            bar.bar_type.spec, cache.mark_price(instrument.id), cache.index_price(instrument.id),
            cache.funding_rate(instrument.id), instrument.id, instrument.quote_currency,
            quote.bid_price, quote.bid_size, position.realized_pnl, position.id, OrderSide.BUY,
            cache.order_lists()[0]):
        check_values(thing)
    for thing in stub.instruments():
        check_values(instrument_from_java(thing))
