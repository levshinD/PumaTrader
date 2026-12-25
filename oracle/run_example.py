#!/usr/bin/env python3
# -------------------------------------------------------------------------------------------------
#  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
#  Modifications Copyright (C) 2026 PumaTrader contributors.
#  Adapted from: nautilus_trader/examples/backtest/crypto_ema_cross_ethusdt_trade_ticks.py @ 3bc9d273
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""
Oracle run: NautilusTrader's EMA-cross example on ETHUSDT trade ticks.

Writes fills, positions and the account report to CSV under ``oracle/output/`` so that the Java
engine's results can later be diffed against them. Run from the repo root:

    oracle/.venv/bin/python oracle/run_example.py
"""

import os
import sys
from decimal import Decimal
from pathlib import Path

import certifi


# python.org builds of Python on macOS ship without CA certificates; the test data download
# needs them.
os.environ.setdefault("SSL_CERT_FILE", certifi.where())

import nautilus_trader  # noqa: E402
from nautilus_trader.adapters.binance import BINANCE_VENUE  # noqa: E402
from nautilus_trader.backtest import BacktestEngine  # noqa: E402
from nautilus_trader.config import BacktestEngineConfig  # noqa: E402
from nautilus_trader.config import RiskEngineConfig  # noqa: E402
from nautilus_trader.execution import MakerTakerFeeModel  # noqa: E402
from nautilus_trader.model import AccountType  # noqa: E402
from nautilus_trader.model import BarType  # noqa: E402
from nautilus_trader.model import Currency  # noqa: E402
from nautilus_trader.model import Money  # noqa: E402
from nautilus_trader.model import OmsType  # noqa: E402
from nautilus_trader.model import TraderId  # noqa: E402
from nautilus_trader.testkit.providers import TestDataProvider  # noqa: E402
from nautilus_trader.testkit.providers import TestInstrumentProvider  # noqa: E402


ORACLE_DIR = Path(__file__).resolve().parent
OUTPUT_DIR = ORACLE_DIR / "output" / "ema_cross_ethusdt"

sys.path.insert(0, str(ORACLE_DIR / "strategies"))

from ema_cross import EMACross  # noqa: E402
from ema_cross import EMACrossConfig  # noqa: E402


def main() -> None:
    engine = BacktestEngine(
        BacktestEngineConfig(
            trader_id=TraderId.from_str("BACKTESTER-001"),
            risk_engine=RiskEngineConfig(bypass=True),
        ),
    )

    eth = Currency.from_str("ETH")
    usdt = Currency.from_str("USDT")
    engine.add_venue(
        venue=BINANCE_VENUE,
        oms_type=OmsType.NETTING,
        account_type=AccountType.CASH,
        base_currency=None,
        starting_balances=[Money(1_000_000, usdt), Money(10, eth)],
        fee_model=MakerTakerFeeModel(
            maker_rate=Decimal("0.0001"),
            taker_rate=Decimal("0.0001"),
        ),
    )

    instrument = TestInstrumentProvider.ethusdt_binance()
    engine.add_instrument(instrument)
    engine.add_data(
        TestDataProvider.trades_from_binance_csv(
            instrument=instrument,
            csv_name="binance/ethusdt-trades.csv",
        ),
    )

    engine.add_strategy(
        EMACross(
            EMACrossConfig(
                instrument_id=instrument.id,
                bar_type=BarType.from_str("ETHUSDT.BINANCE-250-TICK-LAST-INTERNAL"),
                trade_size=Decimal("0.10"),
                fast_ema_period=10,
                slow_ema_period=20,
            ),
        ),
    )
    engine.run()

    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    reports = {
        "fills.csv": engine.generate_order_fills_report(),
        "positions.csv": engine.generate_positions_report(),
        "account.csv": engine.generate_account_report(BINANCE_VENUE),
    }
    for name, frame in reports.items():
        frame.to_csv(OUTPUT_DIR / name)
    (OUTPUT_DIR / "VERSION").write_text(f"nautilus_trader {nautilus_trader.__version__}\n")

    print(f"nautilus_trader {nautilus_trader.__version__}")
    for name, frame in reports.items():
        print(f"{name}: {len(frame)} rows")
    print(f"written to {OUTPUT_DIR}")

    engine.reset()
    engine.dispose()


if __name__ == "__main__":
    main()
