package com.lottery.infrastructure.sharding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HashShardRouterTest {

    private final HashShardRouter router = new HashShardRouter(2, 4);

    @Test
    void sameUserAlwaysGoesToTheSameShard() {
        assertThat(router.locate("alice")).isEqualTo(router.locate("alice"));
    }

    @Test
    void usersAreSpreadOverAllShards() {
        Map<ShardLocation, Integer> users = new HashMap<>();
        for (int i = 0; i < 8_000; i++) {
            users.merge(router.locate("user-" + i), 1, Integer::sum);
        }
        assertThat(users).hasSize(8);
        assertThat(users.values()).allSatisfy(count -> assertThat(count).isBetween(800, 1200));
    }

    @Test
    void listsEveryLocation() {
        assertThat(router.all()).hasSize(8).contains(new ShardLocation(1, 0), new ShardLocation(2, 3));
    }

    @Test
    void slotCountMustBeAPowerOfTwo() {
        assertThatThrownBy(() -> new HashShardRouter(3, 1)).isInstanceOf(IllegalArgumentException.class);
    }
}
