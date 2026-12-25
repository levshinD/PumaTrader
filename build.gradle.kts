tasks.register("parityTest") {
    group = "verification"
    description = "Backtest parity against NautilusTrader (phase 4)."
    doLast {
        throw GradleException(
            "parityTest is not implemented until phase 4. It does not pass yet: see docs/plan.md.",
        )
    }
}
