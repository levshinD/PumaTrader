// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.architecture;

import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Module boundaries from CLAUDE.md: dependencies point downward only. Gradle already stops a
 * module compiling against one it does not declare; this rule pins the intended graph, so that
 * adding a wrong dependency to a build file also fails a test. Keep it in step with the
 * build.gradle.kts files.
 */
@AnalyzeClasses(packages = "io.pumatrader", importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleLayeringTest {

    @ArchTest
    static final ArchRule modulesDependDownwardOnly = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .withOptionalLayers(true)
            .layer("core").definedBy("io.pumatrader.core..")
            .layer("model").definedBy("io.pumatrader.model..")
            .layer("common").definedBy("io.pumatrader.common..")
            .layer("data").definedBy("io.pumatrader.data..")
            .layer("execution").definedBy("io.pumatrader.execution..")
            .layer("risk").definedBy("io.pumatrader.risk..")
            .layer("portfolio").definedBy("io.pumatrader.portfolio..")
            .layer("trading").definedBy("io.pumatrader.trading..")
            .layer("python").definedBy("io.pumatrader.python..")
            .layer("persistence").definedBy("io.pumatrader.persistence..")
            .layer("backtest").definedBy("io.pumatrader.backtest..")
            .layer("live").definedBy("io.pumatrader.live..")
            .layer("adapter").definedBy("io.pumatrader.adapter..")
            .layer("boot").definedBy("io.pumatrader.boot..")
            .layer("testkit").definedBy("io.pumatrader.testkit..")
            .whereLayer("core").mayNotAccessAnyLayer()
            .whereLayer("model").mayOnlyAccessLayers("core")
            .whereLayer("common").mayOnlyAccessLayers("model", "core")
            .whereLayer("data").mayOnlyAccessLayers("common", "model", "core")
            .whereLayer("execution").mayOnlyAccessLayers("common", "model", "core")
            .whereLayer("risk").mayOnlyAccessLayers("common", "model", "core")
            .whereLayer("portfolio").mayOnlyAccessLayers("common", "model", "core")
            .whereLayer("persistence").mayOnlyAccessLayers("common", "model", "core")
            .whereLayer("trading").mayOnlyAccessLayers(
                    "data", "execution", "risk", "portfolio", "common", "model", "core")
            .whereLayer("python").mayOnlyAccessLayers(
                    "trading", "data", "execution", "risk", "portfolio", "common", "model", "core")
            .whereLayer("backtest").mayOnlyAccessLayers(
                    "trading", "persistence", "data", "execution", "risk", "portfolio",
                    "common", "model", "core")
            .whereLayer("live").mayOnlyAccessLayers(
                    "trading", "persistence", "data", "execution", "risk", "portfolio",
                    "common", "model", "core")
            .whereLayer("adapter").mayOnlyAccessLayers(
                    "live", "trading", "persistence", "data", "execution", "risk", "portfolio",
                    "common", "model", "core")
            .whereLayer("boot").mayOnlyAccessLayers(
                    "live", "adapter", "python", "trading", "persistence", "data", "execution",
                    "risk", "portfolio", "common", "model", "core")
            .whereLayer("testkit").mayOnlyAccessLayers("common", "model", "core");
}
