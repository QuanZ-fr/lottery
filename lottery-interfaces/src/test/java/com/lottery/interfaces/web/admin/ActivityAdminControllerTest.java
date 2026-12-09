package com.lottery.interfaces.web.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lottery.application.activity.ActivityAdminService;
import com.lottery.domain.activity.ActivityAction;
import com.lottery.domain.activity.ActivityState;
import com.lottery.domain.activity.NewActivity;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.infrastructure.cache.RedisRateLimiter;
import com.lottery.interfaces.security.SecurityConfiguration;
import com.lottery.interfaces.web.TestTokens;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = ActivityAdminController.class,
        properties = "lottery.security.jwt-secret=" + TestTokens.SECRET)
@Import({SecurityConfiguration.class, ActivityApiMapperImpl.class})
class ActivityAdminControllerTest {

    private static final String ADMIN = TestTokens.withRoles("nora", "lottery-admin");

    private static final String NEW_ACTIVITY = """
            {
              "activityId": 200001,
              "name": "Summer draw",
              "description": "Prizes for loyal customers",
              "beginTime": "2027-06-01T02:00:00+02:00",
              "endTime": "2027-06-30T23:59:59Z",
              "stock": 1000,
              "participationsPerUser": 3,
              "awards": [
                {"awardId": "S-1", "type": "PHYSICAL", "name": "Bike", "content": "Delivered at home"},
                {"awardId": "S-2", "type": "COUPON", "name": "Voucher", "content": "10 EUR"}
              ],
              "strategy": {
                "strategyId": 20001,
                "mode": "SINGLE",
                "awards": [
                  {"awardId": "S-1", "count": 1, "rate": 0.0005},
                  {"awardId": "S-2", "count": 500, "rate": %s}
                ]
              }
            }
            """;

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ActivityAdminService activities;

    @MockitoBean
    RedisRateLimiter limiter;

    @Test
    void nullAwardsAreRejectedAsInvalidInput() throws Exception {
        String withNullAward = NEW_ACTIVITY.formatted("0.25").replace("\"awards\": [", "\"awards\": [null, ");

        mvc.perform(post("/api/v1/admin/activities")
                        .header("Authorization", ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withNullAward))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(activities);
    }

    @Test
    void adminCreatesAnActivity() throws Exception {
        when(activities.create(any()))
                .thenAnswer(call -> call.<NewActivity>getArgument(0).activity());

        mvc.perform(post("/api/v1/admin/activities")
                        .header("Authorization", ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(NEW_ACTIVITY.formatted("0.25")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/admin/activities/200001"))
                .andExpect(jsonPath("$.state").value("EDITING"))
                .andExpect(jsonPath("$.remainingStock").value(1000))
                .andExpect(jsonPath("$.activityId").isString())
                .andExpect(jsonPath("$.beginTime").value("2027-06-01T00:00:00Z"));

        ArgumentCaptor<NewActivity> created = ArgumentCaptor.forClass(NewActivity.class);
        verify(activities).create(created.capture());
        assertThat(created.getValue().activity().creator()).isEqualTo("nora");
        assertThat(created.getValue().strategy().awards())
                .extracting(a -> a.awardName())
                .containsExactly("Bike", "Voucher");
    }

    @Test
    void ratesAboveOneAreRefused() throws Exception {
        mvc.perform(post("/api/v1/admin/activities")
                        .header("Authorization", ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(NEW_ACTIVITY.formatted("0.9999999")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/activities")
                        .header("Authorization", ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(NEW_ACTIVITY.formatted("1")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_ACTIVITY"));
        verifyNoInteractions(activities);
    }

    @Test
    void missingFieldsAreABadRequest() throws Exception {
        mvc.perform(post("/api/v1/admin/activities")
                        .header("Authorization", ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activityId\": 1}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void appliesALifecycleAction() throws Exception {
        when(activities.apply(200001L, ActivityAction.APPROVE, "nora")).thenReturn(ActivityState.APPROVED);

        mvc.perform(post("/api/v1/admin/activities/200001/actions/approve").header("Authorization", ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("APPROVED"));
    }

    @Test
    void refusedTransitionIsAConflict() throws Exception {
        when(activities.apply(eq(200001L), any(), anyString()))
                .thenThrow(new LotteryException(ErrorCode.INVALID_STATE_TRANSITION, "Cannot start"));

        mvc.perform(post("/api/v1/admin/activities/200001/actions/start").header("Authorization", ADMIN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        mvc.perform(post("/api/v1/admin/activities/200001/actions/explode").header("Authorization", ADMIN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void usersWithoutTheAdminRoleAreForbidden() throws Exception {
        mvc.perform(get("/api/v1/admin/activities/1").header("Authorization", TestTokens.user("alice")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(activities);
    }

    @Test
    void keycloakRealmRolesAreUnderstood() throws Exception {
        when(activities.find(1L)).thenThrow(new LotteryException(ErrorCode.ACTIVITY_NOT_FOUND, "No activity 1"));

        mvc.perform(get("/api/v1/admin/activities/1")
                        .header("Authorization", TestTokens.keycloak("nora", "lottery-admin")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACTIVITY_NOT_FOUND"));
    }
}
