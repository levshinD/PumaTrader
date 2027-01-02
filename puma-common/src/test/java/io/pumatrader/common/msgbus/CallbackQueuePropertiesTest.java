// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/dispatch.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/** Upstream's {@code prop_delivery_follows_publication_order_for_every_drain_budget}. */
class CallbackQueuePropertiesTest {

    /** A publication: its parent, whether it nests in the parent's scope, and its recipients. */
    record Node(int parent, boolean scoped, int recipients) {}

    record Delivery(int publication, int recipient) {}

    @Provide
    Arbitrary<List<Node>> nodes() {
        return Combinators.combine(Arbitraries.integers().between(0, 255), Arbitraries.of(true,
                false), Arbitraries.integers().between(1, 3)).as(Node::new)
                .list().ofMinSize(1).ofMaxSize(80);
    }

    @Property(tries = 500)
    void deliveryFollowsPublicationOrderForEveryBudget(@ForAll("nodes") List<Node> nodes) {
        int total = nodes.stream().mapToInt(Node::recipients).sum();
        List<Delivery> first = null;
        for (int budget : new int[] {1, 2, 7, total}) {
            var plan = new Plan(nodes);
            for (int i = 0; i < nodes.size(); i++) {
                if (plan.parent(i) == i) {
                    plan.publish(i);
                }
            }

            int drained = 0;
            while (drained < total) {
                drained = Math.min(total, drained + budget);
                assertThat(plan.queue.drain(budget)).isEqualTo(drained < total);
                assertThat(plan.delivered).hasSize(drained);
            }

            var expected = new ArrayList<Delivery>();
            for (int publication : plan.entered) {
                for (int r = 0; r < nodes.get(publication).recipients(); r++) {
                    expected.add(new Delivery(publication, r));
                }
            }
            assertThat(plan.entered).hasSize(nodes.size());
            assertThat(plan.delivered).isEqualTo(expected);
            if (first == null) {
                first = plan.delivered;
            }
            assertThat(plan.delivered).isEqualTo(first);
        }
    }

    /** Publishes the tree: scoped children inside the publication, others from a callback. */
    private static final class Plan {
        final CallbackQueue queue = new CallbackQueue();
        final List<Node> nodes;
        final List<Integer> entered = new ArrayList<>();
        final List<Delivery> delivered = new ArrayList<>();

        Plan(List<Node> nodes) {
            this.nodes = nodes;
            queue.setQueued(true);
        }

        int parent(int index) {
            return nodes.get(index).parent() % (index + 1);
        }

        void publish(int publication) {
            long enclosing = queue.enterPublication();
            entered.add(publication);
            for (int r = 0; r < nodes.get(publication).recipients(); r++) {
                int recipient = r;
                queue.add(() -> {
                    delivered.add(new Delivery(publication, recipient));
                    if (recipient == 0) {
                        publishChildren(publication, false);
                    }
                });
                if (r == 0) {
                    publishChildren(publication, true);
                }
            }
            queue.exitPublication(enclosing);
        }

        private void publishChildren(int parent, boolean scoped) {
            for (int i = 0; i < nodes.size(); i++) {
                if (i != parent && parent(i) == parent && nodes.get(i).scoped() == scoped) {
                    publish(i);
                }
            }
        }
    }
}
