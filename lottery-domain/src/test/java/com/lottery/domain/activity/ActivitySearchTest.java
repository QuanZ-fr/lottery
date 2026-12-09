package com.lottery.domain.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import org.junit.jupiter.api.Test;

class ActivitySearchTest {
    @Test
    void normalizesBeforeMeasuringFilterLengthAndComputesTheOffset() {
        String name = "x".repeat(64);
        ActivitySearch search = new ActivitySearch(42L, " " + name + " ", "  ", 3, 20);

        assertThat(search.name()).isEqualTo(name);
        assertThat(search.creator()).isNull();
        assertThat(search.offset()).isEqualTo(40);
    }

    @Test
    void rejectsOverlengthFiltersAndInvalidPaging() {
        assertInvalid(() -> new ActivitySearch(null, "x".repeat(65), null, 1, 20));
        assertInvalid(() -> new ActivitySearch(0L, null, null, 1, 20));
        assertInvalid(() -> new ActivitySearch(null, null, null, 0, 20));
        assertInvalid(() -> new ActivitySearch(null, null, null, 1, 101));
    }

    private void assertInvalid(Runnable create) {
        assertThatThrownBy(create::run).isInstanceOfSatisfying(LotteryException.class, e -> assertThat(e.code())
                .isEqualTo(ErrorCode.INVALID_REQUEST));
    }
}
