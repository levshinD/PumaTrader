// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

/**
 * The message bus ({@code msgbus}): publish and subscribe on topics, point-to-point endpoints,
 * request and response, and the bus tap. The bus is owned by the engine thread.
 */
@NullMarked
package io.pumatrader.common.msgbus;

import org.jspecify.annotations.NullMarked;
