/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.shenyu.common.utils;

import org.apache.shenyu.common.dto.PluginData;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Test Cases for PluginOrderResolver.
 */
public final class PluginOrderResolverTest {

    @Test
    public void testMultiPresentAndMultiAbsentTargets() {
        List<PluginOrderResolver.Node> nodes = List.of(
                fixed("a", 10), fixed("b", 20), fixed("c", 30),
                anchored("x", Set.of("a", "b", "d", "f"), Set.of()));
        PluginOrderResolver.Result result = PluginOrderResolver.resolve(nodes, false);
        assertTrue(result.isSolved());
        assertEquals(21, result.getEffectiveOrders().get("x"));
        assertEquals(List.of("a", "b", "x", "c"), orderedNames(result.getEffectiveOrders(), nodes));
    }

    @Test
    public void testBeforeTargetsAndDuplicateOrders() {
        List<PluginOrderResolver.Node> nodes = List.of(
                fixed("a", 10), fixed("b", 20), fixed("c", 30),
                anchored("x", Set.of("a"), Set.of("b", "d")),
                anchored("y", Set.of("a"), Set.of("b", "f")));
        PluginOrderResolver.Result result = PluginOrderResolver.resolve(nodes, false);
        assertTrue(result.isSolved());
        assertEquals(result.getEffectiveOrders().get("x"), result.getEffectiveOrders().get("y"));
        assertEquals(List.of("a", "x", "y", "b", "c"), orderedNames(result.getEffectiveOrders(), nodes));
    }

    @Test
    public void testChainedAnchorDependencies() {
        List<PluginOrderResolver.Node> nodes = List.of(
                fixed("a", 10), anchored("b", Set.of("a"), Set.of()),
                anchored("c", Set.of("b"), Set.of()), anchored("d", Set.of(), Set.of("c")));
        PluginOrderResolver.Result result = PluginOrderResolver.resolve(nodes, false);
        assertTrue(result.isSolved());
        assertEquals(List.of("a", "b", "d", "c"), orderedNames(result.getEffectiveOrders(), nodes));
    }

    @Test
    public void testAfterCycleFails() {
        List<PluginOrderResolver.Node> nodes = List.of(
                anchored("a", Set.of("b"), Set.of()),
                anchored("b", Set.of("c"), Set.of()),
                anchored("c", Set.of("a"), Set.of()));
        PluginOrderResolver.Result result = PluginOrderResolver.resolve(nodes, false);
        assertFalse(result.isSolved());
        assertEquals(Set.of("a", "b", "c"), result.getCyclePlugins());
    }

    @Test
    public void testBeforeAndMixedCycleFail() {
        List<PluginOrderResolver.Node> nodes = List.of(
                anchored("a", Set.of(), Set.of("b")),
                anchored("b", Set.of(), Set.of("a")));
        assertFalse(PluginOrderResolver.resolve(nodes, false).isSolved());
        List<PluginOrderResolver.Node> mixed = List.of(
                fixed("a", 10), anchored("b", Set.of("a"), Set.of("c")),
                anchored("c", Set.of("b"), Set.of()));
        assertFalse(PluginOrderResolver.resolve(mixed, false).isSolved());
    }

    @Test
    public void testUnknownTargetDefersInAdminMode() {
        List<PluginOrderResolver.Node> nodes = List.of(
                fixed("a", 10), anchored("x", Set.of("a", "global"), Set.of()));
        PluginOrderResolver.Result admin = PluginOrderResolver.resolve(nodes, true);
        assertTrue(admin.isSolved());
        assertEquals(Set.of("x"), admin.getDeferredPlugins());
        assertFalse(admin.getEffectiveOrders().containsKey("x"));
        PluginOrderResolver.Result gateway = PluginOrderResolver.resolve(List.of(
                fixed("a", 10), fixed("global", -1), anchored("x", Set.of("a", "global"), Set.of())), false);
        assertTrue(gateway.isSolved());
        assertTrue(gateway.getEffectiveOrders().get("x") > 10);
    }

    @Test
    public void testPluginDataAnchorsEqualityAndDefaults() {
        PluginData first = PluginData.builder().name("x").sort(0).build();
        PluginData second = PluginData.builder().name("x").sort(0).build();
        assertEquals(first, second);
        assertNull(first.getSortAfter());
        second.setSortAfter(Set.of("a"));
        assertFalse(first.equals(second));
    }

    private static PluginOrderResolver.Node fixed(final String name, final int order) {
        return PluginOrderResolver.node(name, order, order, Set.of(), Set.of());
    }

    private static PluginOrderResolver.Node anchored(final String name, final Set<String> after, final Set<String> before) {
        return PluginOrderResolver.node(name, null, 0, after, before);
    }

    private static List<String> orderedNames(final Map<String, Integer> orders, final List<PluginOrderResolver.Node> nodes) {
        return nodes.stream()
                .map(PluginOrderResolver.Node::getName)
                .sorted((left, right) -> {
                    int compare = Integer.compare(orders.get(left), orders.get(right));
                    if (compare != 0) {
                        return compare;
                    }
                    int leftTie = nodes.stream().filter(node -> node.getName().equals(left)).findFirst()
                            .map(PluginOrderResolver.Node::getTieBreakOrder).orElse(0);
                    int rightTie = nodes.stream().filter(node -> node.getName().equals(right)).findFirst()
                            .map(PluginOrderResolver.Node::getTieBreakOrder).orElse(0);
                    return Integer.compare(leftTie, rightTie);
                })
                .toList();
    }
}
