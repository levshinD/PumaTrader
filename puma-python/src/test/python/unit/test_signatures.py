# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Every member of upstream's classes exists with the same parameters, or is listed here.

``oracle/python_signatures.py`` wrote the members of the NautilusTrader wheel.
"""

import ast
import importlib
import inspect
import pathlib

from pumatrader._actor import UNSUPPORTED_HOOKS

ROWS = [line.split("\t") for line in (
    pathlib.Path(__file__).parents[1] / "oracle" / "python-signatures.tsv").read_text().split("\n")
    if line][1:]
MODULES = [importlib.import_module(f"pumatrader.{name}")
           for name in ("core", "model", "common", "trading")]

# Values are not serialized, and events change only the engine's own orders and positions.
NEVER = {
    "from_dict", "from_json", "from_msgpack", "to_dict", "to_json", "to_json_bytes", "to_msgpack",
    "to_msgpack_bytes", "fully_qualified_name", "get_fields", "get_metadata", "from_raw", "apply",
    "create"}
MISSING = {
    # The Python side only reads the cache.
    "Cache": {
        "add", "add_custom_data", "add_instrument_close", "add_yield_curve", "delete_actor",
        "delete_strategy", "dispose", "get", "heartbeat", "load_instrument", "load_synthetic",
        "pool", "pool_profiler", "purge_account_events", "purge_closed_orders",
        "purge_closed_positions", "purge_instrument", "purge_order", "purge_position", "reset",
        "snapshot_position"},
    "Clock": {"new_test"},
    "DataActor": {*UNSUPPORTED_HOOKS, "registered_indicators"},
    # Attributes of the object, not of the class.
    "DataActorConfig": {"actor_id", "log_commands", "log_events"},
    "Strategy": {*UNSUPPORTED_HOOKS, "registered_indicators"},
    "StrategyConfig": {"external_order_instrument_ids"},
    "BarSpecification": {
        "check_information_aggregated", "check_threshold_aggregated", "check_time_aggregated",
        "from_str", "from_timedelta", "get_interval_ns"},
    "BarType": {"Composite", "Standard"},
    "CryptoFuture": {"info", "isin", "tick_scheme"},
    "CryptoOption": {"info", "isin", "tick_scheme"},
    "CryptoPerpetual": {"info", "isin", "tick_scheme"},
    "InstrumentId": {"parse_parent_components"},
    "LimitOrder": {"expire_time_ns", "symbol", "venue"},
    "StopLimitOrder": {"ts_triggered"},
    "StopMarketOrder": {"ts_triggered"},
    "Position": {
        "adjustments", "apply_adjustment", "calculate_pnl", "is_spot_currency",
        "purge_events_for_order"},
}


def class_named(name):
    return next(getattr(module, name) for module in MODULES if hasattr(module, name))


def upstream_parameters(signature):
    """The parameters and their defaults, where ``...`` is a default that upstream hides."""
    a = ast.parse(f"def f{signature}: pass").body[0].args
    positional = a.posonlyargs + a.args
    defaults = [None] * (len(positional) - len(a.defaults)) + a.defaults
    return [(p.arg, default and ast.unparse(default)) for p, default in (
        *zip(positional, defaults, strict=True),
        *zip(a.kwonlyargs, a.kw_defaults, strict=True)) if p.arg not in ("self", "cls")]


def our_parameters(function):
    return [(p.name, None if p.default is p.empty else repr(p.default))
            for p in inspect.signature(function).parameters.values() if p.name != "self"]


def test_every_member_has_upstreams_parameters():
    compared = 0
    for name, member, signature in ROWS:
        cls = class_named(name)
        where = f"{name}.{member}"
        listed = member in NEVER or member in MISSING.get(name, ())
        raw = inspect.getattr_static(cls, member, None)
        if raw is None:
            assert listed, f"{where} is missing"
            continue
        assert member not in MISSING.get(name, ()), f"{where} is not missing"
        if hasattr(raw, "unsupported") or member == "portfolio":
            continue
        function = getattr(cls, member)
        assert callable(function) == bool(signature), where
        if signature:
            expected = upstream_parameters(signature)
            actual = our_parameters(function)
            assert [n for n, _ in actual] == [n for n, _ in expected], where
            for (_, ours), (parameter, theirs) in zip(actual, expected, strict=True):
                assert theirs in (ours, "Ellipsis") and (ours is None) == (theirs is None), (
                    f"{where}({parameter}) defaults to {ours}, not {theirs}")
        compared += 1
    assert compared > 1000, compared
