// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Which Python strategy to load, and its config.
 *
 * <p>Without a config class, the strategy is built with no arguments and {@code config} must be
 * empty. The values of {@code config} become keyword arguments of the config class. They can be
 * {@link String}, {@link Boolean}, {@link Integer}, {@link Long}, {@link Double},
 * {@link io.pumatrader.core.Decimal}, any model type that {@code pumatrader.model} has, or a list
 * of these.
 *
 * @param file the Python source file
 * @param strategyClass the name of the {@code Strategy} subclass in the file
 * @param configClass the name of its config class in the file, or null
 * @param config the config class's arguments, by name
 */
public record PythonStrategySpec(Path file, String strategyClass, @Nullable String configClass,
        Map<String, Object> config) {

    /** @throws IllegalArgumentException if there are config values and no config class */
    public PythonStrategySpec {
        config = Collections.unmodifiableMap(new LinkedHashMap<>(config));
        if (configClass == null && !config.isEmpty()) {
            throw new IllegalArgumentException("Config values need a config class: " + config);
        }
    }

    /** A strategy that takes no config. */
    public static PythonStrategySpec of(Path file, String strategyClass) {
        return new PythonStrategySpec(file, strategyClass, null, Map.of());
    }
}
