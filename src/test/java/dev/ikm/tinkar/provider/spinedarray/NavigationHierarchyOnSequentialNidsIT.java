/*
 * Copyright © 2015 Integrated Knowledge Management (support@ikm.dev)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.ikm.tinkar.provider.spinedarray;

import dev.ikm.tinkar.common.id.LongIdCollection;
import dev.ikm.tinkar.common.id.LongIds;
import dev.ikm.tinkar.common.id.Nid;
import dev.ikm.tinkar.common.service.CachingService;
import dev.ikm.tinkar.common.service.DataServiceController;
import dev.ikm.tinkar.common.service.DataUriOption;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.service.ServiceExclusionGroup;
import dev.ikm.tinkar.common.service.ServiceLifecycleManager;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.navigation.calculator.ConceptBitSet;
import dev.ikm.tinkar.coordinate.navigation.calculator.NavigationCalculator;
import dev.ikm.tinkar.coordinate.navigation.calculator.NavigationHierarchy;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.stamp.calculator.StampCalculator;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.PatternEntityVersion;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.SemanticRecord;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.fixtures.TestConstants;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.KernelPattern;
import dev.ikm.tinkar.terms.State;
import org.eclipse.collections.api.factory.Lists;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The navigation hierarchy held in memory, on a store that names its components by int nids.
 *
 * <p>A 64-bit nid says which concept it names, so a set of concepts places each one by its element
 * sequence. An int nid says nothing, and the concepts are placed by a table in the order they are
 * first asked about. These tests ask the same questions of the hierarchy in memory and of the store,
 * on the starter set as the reasoner classified it, in this plugin's ephemeral store.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class NavigationHierarchyOnSequentialNidsIT {

    private static final ConceptFacade CHILD = KernelConcept.ENGLISH_LANGUAGE;
    private static final ConceptFacade ADDED_PARENT = KernelConcept.DESCRIPTION_TYPE;

    private final File starterSet = TestConstants.PB_STARTER_DATA_REASONED;
    private long[] concepts;

    @BeforeAll
    void startWithTheStarterSetQueued() {
        assertTrue(starterSet.isFile(), "No starter set at " + starterSet);
        CachingService.clearAll();
        DataServiceController<?> controller = PrimitiveData.getControllerOptions().stream()
                .filter(candidate -> SpinedArrayProvider.LoadController.CONTROLLER_NAME.equals(candidate.controllerName()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No controller named " + SpinedArrayProvider.LoadController.CONTROLLER_NAME));
        controller.setDataUriOption(new DataUriOption(starterSet.getName(), starterSet.toURI()));
        ServiceLifecycleManager.get().selectServiceForGroup(ServiceExclusionGroup.DATA_PROVIDER, controller.getClass());
        PrimitiveData.start();
        Set<Long> nids = ConcurrentHashMap.newKeySet();
        EntityService.get().forEachConceptEntity(concept -> nids.add(concept.nid()));
        concepts = nids.stream().mapToLong(Long::longValue).sorted().toArray();
    }

    @AfterAll
    void stop() {
        PrimitiveData.stop();
    }

    private static NavigationCalculator stated() {
        return Calculators.Navigation.stated(Coordinates.Stamp.DevelopmentLatestActiveOnly(),
                Lists.immutable.of(Coordinates.Language.UsEnglishRegularName()));
    }

    private static Map<String, NavigationCalculator> calculators() {
        Map<String, NavigationCalculator> calculators = new LinkedHashMap<>();
        calculators.put("the default view", Calculators.View.Default());
        calculators.put("stated navigation, active versions", stated());
        return calculators;
    }

    @Test
    @Order(1)
    @DisplayName("This store names its components by int nids")
    void thisStoreNamesItsComponentsByIntNids() {
        assertTrue(concepts.length > 1000, "the starter set's concepts: " + concepts.length);
        assertFalse(Nid.isValid64(KernelConcept.ROOT_VERTEX.nid()),
                "these tests are of int nids; a 64-bit store is tested in tinkar-core");
    }

    @Test
    @Order(2)
    @DisplayName("Descendants and ancestors from memory are the store's, for every concept")
    void everyConceptsDescendantsAndAncestorsAreTheStores() {
        calculators().forEach((name, calculator) -> {
            inMemory(calculator);
            compareEveryConcept(name, calculator);
        });
    }

    @Test
    @Order(3)
    @DisplayName("A walk from a set, and its tops and bottoms, are what its members' walks in the store say")
    void aSetsWalksTopsAndBottomsAreTheStores() {
        calculators().forEach((name, calculator) -> {
            NavigationHierarchy hierarchy = inMemory(calculator);
            for (ConceptBitSet set : sampleSets(calculator)) {
                String of = name + ", a set of " + set.size() + ": ";
                Set<Long> below = new TreeSet<>();
                Set<Long> above = new TreeSet<>();
                Set<Long> tops = new TreeSet<>();
                Set<Long> bottoms = new TreeSet<>();
                set.forEach(nid -> {
                    Set<Long> belowThis = storeWalk(calculator, nid, true);
                    Set<Long> aboveThis = storeWalk(calculator, nid, false);
                    below.addAll(belowThis);
                    above.addAll(aboveThis);
                    if (aboveThis.stream().noneMatch(other -> other != nid && set.contains(other))) {
                        tops.add(nid);
                    }
                    if (belowThis.stream().noneMatch(other -> other != nid && set.contains(other))) {
                        bottoms.add(nid);
                    }
                });
                assertEquals(below, asSet(hierarchy.descendantsOf(set)), of + "descendants");
                assertEquals(above, asSet(hierarchy.ancestorsOf(set)), of + "ancestors");
                assertEquals(tops, asSet(hierarchy.withNoneAbove(set)), of + "members with no other member above");
                assertEquals(bottoms, asSet(hierarchy.withNoneBelow(set)), of + "members with no other member below");
            }
        });
    }

    @Test
    @Order(4)
    @DisplayName("A navigation semantic written again is read again, without reading the hierarchy afresh")
    void aNavigationSemanticWrittenAgainIsReadAgain() {
        NavigationCalculator stated = stated();
        NavigationHierarchy hierarchy = inMemory(stated);
        long parent = ADDED_PARENT.nid();
        long child = CHILD.nid();
        assertFalse(asSet(stated.descendentsOf(parent)).contains(child),
                "precondition: " + CHILD + " is not below " + ADDED_PARENT);

        long pattern = KernelPattern.STATED_NAVIGATION_PATTERN.nid();
        Transaction transaction = Transaction.make("Add a child to a navigation semantic");
        ViewCoordinateRecord coordinate = Calculators.View.Default().viewCoordinateRecord();
        StampEntity<?> stamp = transaction.getStamp(State.ACTIVE, coordinate.getAuthorNidForChanges(),
                coordinate.getDefaultModuleNid(), coordinate.getDefaultPathNid());
        writeLink(transaction, stamp, pattern, parent, KernelConcept.RELATIONSHIP_DESTINATION, child);
        writeLink(transaction, stamp, pattern, child, KernelConcept.RELATIONSHIP_ORIGIN, parent);
        transaction.commit();

        assertTrue(asSet(stated.descendentsOf(parent)).contains(child), CHILD + " is below " + ADDED_PARENT + " now");
        assertTrue(asSet(stated.ancestorsOf(child)).contains(parent), ADDED_PARENT + " is above " + CHILD + " now");
        assertTrue(hierarchy.inMemory(), "two changed concepts are read again; the hierarchy stays in memory");
        compareEveryConcept("stated navigation after a link was added", stated);
    }

    // ── The store's answer ───────────────────────────────────────────────────

    private static Set<Long> storeWalk(NavigationCalculator calculator, long start, boolean down) {
        Set<Long> found = new TreeSet<>();
        List<Long> waiting = new ArrayList<>();
        waiting.add(start);
        while (!waiting.isEmpty()) {
            long nid = waiting.removeLast();
            long[] next = (down ? calculator.unsortedChildrenOf(nid) : calculator.unsortedParentsOf(nid)).toArray();
            for (long reached : next) {
                if (found.add(reached)) {
                    waiting.add(reached);
                }
            }
        }
        return found;
    }

    private void compareEveryConcept(String name, NavigationCalculator calculator) {
        assertTrue(calculator.hierarchy().inMemory(), name + ": the answers compared come from memory");
        long links = 0;
        for (long nid : concepts) {
            Set<Long> below = storeWalk(calculator, nid, true);
            assertEquals(below, asSet(calculator.descendentsOf(nid)), name + ": descendants of " + PrimitiveData.text(nid));
            assertEquals(storeWalk(calculator, nid, false), asSet(calculator.ancestorsOf(nid)),
                    name + ": ancestors of " + PrimitiveData.text(nid));
            links += below.size();
        }
        assertTrue(links > concepts.length, name + ": the hierarchy compared is not an empty one: " + links);
    }

    /** Asks which concepts of a set have a child, which reads the hierarchy into memory when it is not there. */
    private static NavigationHierarchy inMemory(NavigationCalculator calculator) {
        NavigationHierarchy hierarchy = calculator.hierarchy();
        assertTrue(hierarchy.withChildren(ConceptBitSet.empty()).isEmpty(), "no concept of an empty set has a child");
        assertTrue(hierarchy.inMemory(), "the question read the hierarchy into memory");
        return hierarchy;
    }

    private List<ConceptBitSet> sampleSets(NavigationCalculator calculator) {
        List<ConceptBitSet> sets = new ArrayList<>();
        sets.add(ConceptBitSet.empty());
        // a concept together with one below it
        sets.add(ConceptBitSet.of(KernelConcept.LANGUAGE.nid(), KernelConcept.CZECH_LANGUAGE.nid()));
        sets.add(ConceptBitSet.of(calculator.unsortedChildrenOf(KernelConcept.ROOT_VERTEX.nid()).toArray()));
        ConceptBitSet everySeventh = ConceptBitSet.empty();
        for (int i = 0; i < concepts.length; i += 7) {
            everySeventh.add(concepts[i]);
        }
        sets.add(everySeventh);
        sets.add(ConceptBitSet.of(concepts));
        return sets;
    }

    private static Set<Long> asSet(LongIdCollection nids) {
        Set<Long> set = new TreeSet<>();
        for (long nid : nids.toArray()) {
            set.add(nid);
        }
        return set;
    }

    private static Set<Long> asSet(ConceptBitSet concepts) {
        Set<Long> set = new TreeSet<>();
        concepts.forEach(set::add);
        assertEquals(set.size(), concepts.size(), "a set's size is the number of its concepts");
        return set;
    }

    /** Writes a version of a concept's navigation semantic with one more concept in one of its fields. */
    private static void writeLink(Transaction transaction, StampEntity<?> stamp, long patternNid, long conceptNid,
                                  ConceptFacade fieldMeaning, long addedNid) {
        StampCalculator stamps = Calculators.Stamp.DevelopmentLatest();
        Latest<PatternEntityVersion> pattern = stamps.latest(patternNid);
        int field = pattern.get().indexForMeaning(fieldMeaning);
        SemanticEntity<?> semantic = EntityService.get().semanticsForComponentOfPattern(conceptNid, patternNid)
                .findFirst().orElseThrow();
        Latest<SemanticEntityVersion> latest = stamps.latest(semantic.nid());
        List<Object> fields = new ArrayList<>(latest.get().fieldValues().toList());
        long[] listed = ((LongIdCollection) fields.get(field)).toArray();
        long[] withAdded = Arrays.copyOf(listed, listed.length + 1);
        withAdded[listed.length] = addedNid;
        fields.set(field, LongIds.set.of(withAdded));
        SemanticRecord updated = stamps.updateFields(semantic.nid(), Lists.immutable.ofAll(fields), stamp.nid());
        transaction.addComponent(updated);
        EntityService.get().putEntity(updated);
    }
}
