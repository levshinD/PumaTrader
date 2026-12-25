// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

/**
 * Orders: the state machine, the shared {@link io.pumatrader.model.orders.OrderCore} and the
 * order types. Orders are mutable and owned by the engine thread.
 */
@NullMarked
package io.pumatrader.model.orders;

import org.jspecify.annotations.NullMarked;
