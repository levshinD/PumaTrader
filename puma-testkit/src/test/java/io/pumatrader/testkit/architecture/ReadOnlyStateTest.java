// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.architecture;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.type;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import io.pumatrader.common.actor.DataActor;
import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.cache.CacheView;
import io.pumatrader.common.component.ComponentBase;
import io.pumatrader.common.factories.BracketBuilder;
import io.pumatrader.common.factories.FactoryOrderBuilder;
import io.pumatrader.common.factories.OrderFactory;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.position.MutablePosition;

/**
 * Strategies get read-only orders and positions (kernel.md): nothing they can call returns a type
 * that changes engine state, not even inside a list. This stops mistakes, not a deliberate cast.
 */
@AnalyzeClasses(packages = "io.pumatrader", importOptions = ImportOption.DoNotIncludeTests.class)
class ReadOnlyStateTest {

    /** What strategies call, and actors of every kind. */
    private static final DescribedPredicate<JavaClass> STRATEGY_API = type(CacheView.class)
            .or(type(OrderFactory.class))
            .or(type(BracketBuilder.class))
            .or(assignableTo(FactoryOrderBuilder.class))
            .or(type(ComponentBase.class))
            .or(assignableTo(DataActor.class))
            .as("the API strategies use");

    /** The mutable types, and the order classes, which are all mutable. */
    private static final DescribedPredicate<JavaClass> MUTABLE = assignableTo(MutableOrder.class)
            .or(assignableTo(MutablePosition.class))
            .or(assignableTo(Cache.class));

    @ArchTest
    static final ArchRule strategiesGetReadOnlyState = methods()
            .that().arePublic().or().areProtected()
            .and().areDeclaredInClassesThat(STRATEGY_API)
            .should(notReturnMutableState());

    private static ArchCondition<JavaMethod> notReturnMutableState() {
        return new ArchCondition<>("not return a mutable order, a mutable position or the cache") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                method.getReturnType().getAllInvolvedRawTypes().stream()
                        .filter(MUTABLE)
                        .forEach(found -> events.add(SimpleConditionEvent.violated(method,
                                method.getFullName() + " returns " + found.getName())));
            }
        };
    }
}
