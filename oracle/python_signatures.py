# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------
"""Writes the members of NautilusTrader's Python classes, for PumaTrader's test_signatures.py.

Each row is a class, a member and its signature, which is empty for a property.
Run with: oracle/.venv/bin/python -I oracle/python_signatures.py
"""

import inspect

import nautilus_trader.common as common
import nautilus_trader.core as core
import nautilus_trader.model as model
import nautilus_trader.trading as trading

CLASSES = {
    core: ("UUID4",),
    common: ("Cache", "Clock", "DataActor", "DataActorConfig", "OrderFactory", "TimeEvent"),
    trading: ("Strategy", "StrategyConfig"),
    model: (
        "Bar", "BarSpecification", "BarType", "CryptoFuture", "CryptoOption", "CryptoPerpetual",
        "Currency", "FundingRateUpdate", "IndexPriceUpdate", "InstrumentId", "LimitOrder",
        "MarkPriceUpdate", "MarketOrder", "Money", "OrderAccepted", "OrderCancelDenied",
        "OrderCancelRejected", "OrderCanceled", "OrderDenied", "OrderEmulated", "OrderExpired",
        "OrderFillVoided", "OrderFilled", "OrderInitialized", "OrderList", "OrderModifyDenied",
        "OrderModifyRejected", "OrderPendingCancel", "OrderPendingUpdate", "OrderRejected",
        "OrderReleased", "OrderSubmitted", "OrderTriggered", "OrderUpdated", "Position",
        "PositionChanged", "PositionClosed", "PositionOpened", "Price", "Quantity", "QuoteTick",
        "StopLimitOrder", "StopMarketOrder", "TradeTick"),
}


def main():
    print("class\tmember\tsignature")
    for module, names in CLASSES.items():
        for name in names:
            cls = getattr(module, name)
            for member in sorted(dir(cls)):
                if member.startswith("_"):
                    continue
                value = inspect.getattr_static(cls, member)
                signature = ""
                if callable(getattr(cls, member)) or isinstance(value, staticmethod):
                    signature = str(inspect.signature(getattr(cls, member)))
                print(name, member, signature, sep="\t")


if __name__ == "__main__":
    main()
