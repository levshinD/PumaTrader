// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/data_actor.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import io.pumatrader.model.identifiers.ComponentId;
import java.util.Objects;

/**
 * An actor's configuration ({@code DataActorConfig}).
 *
 * @param componentId the actor's ID; upstream's default, when none is given, is {@code DataActor}
 * @param logEvents whether events are logged
 * @param logCommands whether the commands the actor sends are logged
 */
public record DataActorConfig(ComponentId componentId, boolean logEvents, boolean logCommands) {

    /** The ID an actor gets when its config names none. */
    public static final ComponentId DEFAULT_COMPONENT_ID = new ComponentId("DataActor");

    public DataActorConfig {
        Objects.requireNonNull(componentId, "componentId");
    }

    /** The default config: ID {@code DataActor}, logging events and commands. */
    public static DataActorConfig defaults() {
        return new DataActorConfig(DEFAULT_COMPONENT_ID, true, true);
    }

    /** The default config with another ID. */
    public static DataActorConfig withId(String componentId) {
        return new DataActorConfig(new ComponentId(componentId), true, true);
    }
}
