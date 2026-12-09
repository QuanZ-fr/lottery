package com.lottery.interfaces.web.draw;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lottery.application.draw.DrawOutcome;
import com.lottery.application.draw.DrawService;
import com.lottery.domain.award.Award;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.infrastructure.cache.RedisRateLimiter;
import com.lottery.interfaces.security.SecurityConfiguration;
import com.lottery.interfaces.web.TestTokens;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = DrawController.class, properties = "lottery.security.jwt-secret=" + TestTokens.SECRET)
@Import(SecurityConfiguration.class)
class DrawControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    DrawService draws;

    @MockitoBean
    RedisRateLimiter limiter;

    @BeforeEach
    void allowRequests() {
        when(limiter.tryAcquire(anyString(), anyInt(), any())).thenReturn(true);
    }

    @Test
    void requestsWithoutAValidTokenAreRejected() throws Exception {
        mvc.perform(post("/api/v1/activities/100001/draws")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/activities/100001/draws").header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(draws);
    }

    @Test
    void drawsForTheTokenSubjectAndReturnsThePrize() throws Exception {
        when(draws.draw("alice", 100001L, null))
                .thenReturn(new DrawOutcome.Won(100001L, new Award("3", AwardType.COUPON, "Tablet", "Code")));

        mvc.perform(post("/api/v1/activities/100001/draws").header("Authorization", TestTokens.user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.won").value(true))
                .andExpect(jsonPath("$.prize.name").value("Tablet"))
                .andExpect(jsonPath("$.prize.type").value("COUPON"));
    }

    @Test
    void losingIsANormalOutcome() throws Exception {
        when(draws.draw("alice", 100001L, null)).thenReturn(new DrawOutcome.Lost(100001L));

        mvc.perform(post("/api/v1/activities/100001/draws").header("Authorization", TestTokens.user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.won").value(false))
                .andExpect(jsonPath("$.prize").doesNotExist());
    }

    @Test
    void businessErrorsBecomeProblemDetails() throws Exception {
        when(draws.draw(anyString(), anyLong(), org.mockito.ArgumentMatchers.isNull()))
                .thenThrow(new LotteryException(ErrorCode.SOLD_OUT, "Sold out"));
        mvc.perform(post("/api/v1/activities/1/draws").header("Authorization", TestTokens.user("alice")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SOLD_OUT"));

        doThrow(new LotteryException(ErrorCode.ACTIVITY_NOT_RUNNING, "Closed"))
                .when(draws)
                .draw(anyString(), anyLong(), org.mockito.ArgumentMatchers.isNull());
        mvc.perform(post("/api/v1/activities/1/draws").header("Authorization", TestTokens.user("alice")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("ACTIVITY_NOT_RUNNING"));
    }

    @Test
    void invalidInputIsRejectedBeforeTheDraw() throws Exception {
        mvc.perform(post("/api/v1/activities/0/draws").header("Authorization", TestTokens.user("alice")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/draws/profile")
                        .header("Authorization", TestTokens.user("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profile\":{}}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(draws);
    }

    @Test
    void profileDrawPassesTheProfile() throws Exception {
        when(draws.drawForProfile("alice", 7L, Map.of("age", "30"), null)).thenReturn(new DrawOutcome.Lost(100002L));

        mvc.perform(post("/api/v1/draws/profile")
                        .header("Authorization", TestTokens.user("alice"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"treeId\":7,\"profile\":{\"age\":\"30\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activityId").value("100002"));
    }

    @Test
    void tooManyDrawsAreRateLimited() throws Exception {
        when(limiter.tryAcquire(anyString(), anyInt(), any())).thenReturn(false);

        mvc.perform(post("/api/v1/activities/1/draws").header("Authorization", TestTokens.user("alice")))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        verify(limiter).tryAcquire(eq("draw:alice"), anyInt(), any());
        verifyNoInteractions(draws);
    }
}
