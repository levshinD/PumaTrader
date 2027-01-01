# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Ported from: nautilus_trader/crates/common/src/python/actor.rs @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""What strategies and actors get from the engine, and the base class of actors."""

from pumatrader._actor import Component
from pumatrader._actor import DataResponse
from pumatrader._cache import Cache
from pumatrader._clock import Clock
from pumatrader._clock import TimeEvent
from pumatrader._factory import OrderFactory
from pumatrader._java import check_type
from pumatrader._logging import ComponentState
from pumatrader._logging import Logger
from pumatrader._types import ActorId
from pumatrader._unsupported import unsupported

__all__ = [
    "Cache",
    "Clock",
    "ComponentState",
    "DataActor",
    "DataActorConfig",
    "DataResponse",
    "Logger",
    "OrderFactory",
    "TimeEvent",
]


class DataActorConfig:
    """An actor's settings.

    A subclass adds its own settings in ``__init__``. The settings below are read from the
    constructor's keyword arguments, so a subclass that takes ``**kwargs`` accepts them too.
    """

    def __new__(cls, actor_id=None, log_events=True, log_commands=True, **_kwargs):
        config = object.__new__(cls)
        config.actor_id = None if actor_id is None else check_type(actor_id, ActorId)
        config.log_events = check_type(log_events, bool)
        config.log_commands = check_type(log_commands, bool)
        return config

    def __init__(self, *args, **kwargs):
        pass


@unsupported(
    {
        "blockchain data": (
            "subscribe_blocks",
            "subscribe_pool",
            "subscribe_pool_swaps",
            "subscribe_pool_liquidity_updates",
            "subscribe_pool_fee_collects",
            "subscribe_pool_flash_events",
            "unsubscribe_blocks",
            "unsubscribe_pool",
            "unsubscribe_pool_swaps",
            "unsubscribe_pool_liquidity_updates",
            "unsubscribe_pool_fee_collects",
            "unsubscribe_pool_flash_events",
        ),
    })
class DataActor(Component):
    """The base class of an actor, which receives data and has no orders.

    Override the ``on_*`` methods to react to events. They run on the engine's only thread, so
    they must never block. An error in one is logged and the run continues.

    The clock, the cache, the log and the commands work once the engine has registered the actor,
    which is after ``__init__`` and before ``on_start``.
    """

    _noun = "DataActor"
    _short_noun = "Actor"

    @property
    def actor_id(self):
        """The actor's ID: the configured one, or its class name."""
        configured = getattr(self._config, "actor_id", None)
        return (ActorId(type(self).__name__) if configured is None
                else check_type(configured, ActorId))


for _name in __all__:
    globals()[_name].__module__ = __name__
del _name
