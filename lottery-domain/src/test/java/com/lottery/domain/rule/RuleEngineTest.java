package com.lottery.domain.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tree of the demo data: gender first, then age below or from 25. */
class RuleEngineTest {

    private final RuleTreeRepository trees = mock(RuleTreeRepository.class);
    private final RuleEngine engine = new RuleEngine(trees);

    @BeforeEach
    void demoTree() {
        Map<Long, RuleTree.Node> nodes = Map.of(
                1L, branch(1, "userGender", line(11, RuleOperator.EQUAL, "man"), line(12, RuleOperator.EQUAL, "woman")),
                11L,
                        branch(
                                11,
                                "userAge",
                                line(111, RuleOperator.LESS, "25"),
                                line(112, RuleOperator.GREATER_OR_EQUAL, "25")),
                12L,
                        branch(
                                12,
                                "userAge",
                                line(121, RuleOperator.LESS, "25"),
                                line(122, RuleOperator.GREATER_OR_EQUAL, "25")),
                111L, leaf(111, "100001"),
                112L, leaf(112, "100002"),
                121L, leaf(121, "100003"),
                122L, leaf(122, "100004"));
        when(trees.find(7L)).thenReturn(Optional.of(new RuleTree(7L, "audience", 1L, nodes)));
    }

    @Test
    void walksToTheLeafMatchingTheProfile() {
        assertThat(engine.decide(7L, Map.of("gender", "man", "age", "24"))).contains("100001");
        assertThat(engine.decide(7L, Map.of("gender", "man", "age", "25"))).contains("100002");
        assertThat(engine.decide(7L, Map.of("gender", "woman", "age", "40"))).contains("100004");
    }

    @Test
    void noMatchWhenAFactIsMissingOrUnexpected() {
        assertThat(engine.decide(7L, Map.of("gender", "man"))).isEmpty();
        assertThat(engine.decide(7L, Map.of("gender", "other", "age", "30"))).isEmpty();
        assertThat(engine.decide(7L, Map.of("gender", "man", "age", "unknown"))).isEmpty();
    }

    private static RuleTree.Node branch(long id, String key, RuleTree.Line... lines) {
        return new RuleTree.Node(id, false, key, null, List.of(lines));
    }

    private static RuleTree.Node leaf(long id, String value) {
        return new RuleTree.Node(id, true, null, value, List.of());
    }

    private static RuleTree.Line line(long to, RuleOperator operator, String limit) {
        return new RuleTree.Line(to, operator, limit);
    }
}
