// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;

/**
 * Determinism rule from CLAUDE.md: the core never reads wall-clock time. Time comes only from
 * the engine's Clock. Exempt are the live edge (puma-live, adapters, puma-boot) and the
 * LiveClock class itself, which is the one place the core may read the system clock.
 */
@AnalyzeClasses(packages = "io.pumatrader", importOptions = ImportOption.DoNotIncludeTests.class)
class DeterminismTest {

    private static final String[] CORE_PACKAGES = {
        "io.pumatrader.core..", "io.pumatrader.model..", "io.pumatrader.common..",
        "io.pumatrader.data..", "io.pumatrader.execution..", "io.pumatrader.risk..",
        "io.pumatrader.portfolio..", "io.pumatrader.trading..", "io.pumatrader.python..",
        "io.pumatrader.backtest..", "io.pumatrader.persistence..",
    };

    @ArchTest
    static final ArchRule coreNeverReadsWallClock = noClasses()
            .that().resideInAnyPackage(CORE_PACKAGES)
            .and().doNotHaveSimpleName("LiveClock")
            .should().callMethod(System.class, "currentTimeMillis")
            .orShould().callMethod(System.class, "nanoTime")
            .orShould().callMethod(Instant.class, "now")
            .orShould().callMethod(LocalDateTime.class, "now")
            .orShould().callMethod(OffsetDateTime.class, "now")
            .orShould().callMethod(ZonedDateTime.class, "now")
            .orShould().callMethod(Clock.class, "systemUTC")
            .orShould().callMethod(Clock.class, "systemDefaultZone")
            .allowEmptyShould(true)
            .because("time in the core comes only from the engine Clock (CLAUDE.md, determinism rules)");
}
