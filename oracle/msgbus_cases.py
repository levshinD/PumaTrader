# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""
Drives NautilusTrader's message bus and writes what it delivers, for `MessageBusOracleTest`.

Each row is `kind<TAB>input<TAB>expected`.

    match   topic|pattern        true or false: whether a subscriber on the pattern receives a
                                 publish on the topic
    script  op;op;...            the handler IDs each `pub` reached, in order, joined by `,`;
                                 one group per `pub`, joined by `;`

Script ops are `sub:pattern:handler:priority`, `unsub:pattern:handler` and `pub:topic`. A
pattern is held by at most one handler at a time: the wheel's Python handlers have IDs derived
from their address, so the order between two handlers on the same pattern and priority is not
reproducible, and the ported upstream tests pin that tie-break instead.

All wheel buses share one thread-local bus, so the script disposes it between cases.

    oracle/.venv/bin/python -I oracle/msgbus_cases.py \\
        > puma-common/src/test/resources/oracle/msgbus-cases.tsv
"""

import random
import sys

from nautilus_trader.common import MessageBus
from nautilus_trader.model import TraderId

BUS = MessageBus(TraderId("TRADER-001"))

TOPIC_CHARS = "ab.é"
PATTERN_CHARS = "ab.é?*"


def match_case(topic: str, pattern: str) -> bool:
    BUS.dispose()
    got = []
    BUS.subscribe(pattern, lambda m: got.append(m), 0)
    BUS.publish(topic, "m")
    return bool(got)


def derived_pattern(topic: str, rng: random.Random) -> str:
    """A pattern drawn from the topic, as upstream's `generate_pattern_from_topic`."""
    out = []
    for c in topic:
        value = rng.random()
        if value < 0.1:
            out.append("*")
        elif value < 0.3:
            out.append("?")
        elif value >= 0.5:
            out.append(c)
    return "".join(out)


def match_rows(rng: random.Random) -> list[str]:
    rows = []
    fixed = [
        ("a", "*"), ("é", "?"), ("é", "??"), ("éa", "é?"), ("data.quotes.X", "data.*"),
        ("data.quotes.X", "data.*.X"), ("ab", "a**b"), ("a", "*?*"), ("aaa", "a*a*a"),
    ]
    for topic, pattern in fixed:
        rows.append(f"match\t{topic}|{pattern}\t{str(match_case(topic, pattern)).lower()}")
    for _ in range(1500):
        topic = "".join(rng.choice(TOPIC_CHARS) for _ in range(rng.randint(1, 8)))
        if rng.random() < 0.5:
            pattern = "".join(rng.choice(PATTERN_CHARS) for _ in range(rng.randint(1, 8)))
        else:
            pattern = derived_pattern(topic, rng)
        if not pattern.strip():
            continue
        rows.append(f"match\t{topic}|{pattern}\t{str(match_case(topic, pattern)).lower()}")
    return rows


TOPICS = ["data.quotes.X", "data.quotes.Y", "data.trades.X", "events.order.S1", "a.b"]
PATTERNS = [
    "data.quotes.X", "data.quotes.*", "data.*", "data.*.X", "*", "*.X", "data.quotes.?",
    "events.order.*", "events.*", "a.b", "a.*", "?.b", "data.trades.X", "data.?????s.*",
]


def script_row(rng: random.Random) -> str:
    BUS.dispose()
    handlers = {}
    owner = {}
    groups = []
    ops = []
    received = []

    def handler_for(name):
        if name not in handlers:
            handlers[name] = lambda m, n=name: received.append(n)
        return handlers[name]

    for _ in range(rng.randint(5, 40)):
        roll = rng.random()
        if roll < 0.5:
            free = [p for p in PATTERNS if p not in owner]
            if not free:
                continue
            pattern = rng.choice(free)
            name = f"h{rng.randint(0, 5)}"
            priority = rng.choice([0, 0, 0, 1, 5, 10])
            owner[pattern] = name
            BUS.subscribe(pattern, handler_for(name), priority)
            ops.append(f"sub:{pattern}:{name}:{priority}")
        elif roll < 0.65 and owner:
            pattern = rng.choice(sorted(owner))
            name = owner.pop(pattern)
            BUS.unsubscribe(pattern, handler_for(name))
            ops.append(f"unsub:{pattern}:{name}")
        else:
            topic = rng.choice(TOPICS)
            received.clear()
            BUS.publish(topic, "m")
            ops.append(f"pub:{topic}")
            groups.append(",".join(received))
    return f"script\t{';'.join(ops)}\t{';'.join(groups)}"


def main() -> None:
    rng = random.Random(20261227)
    rows = match_rows(rng)
    rows.extend(script_row(rng) for _ in range(300))
    sys.stdout.write("\n".join(rows) + "\n")


if __name__ == "__main__":
    main()
