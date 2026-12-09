package com.lottery.test.ops;

import com.lottery.application.process.deploy.IActivityDeployProcess;
import com.lottery.domain.activity.model.aggregates.ActivityInfoLimitPageRich;
import com.lottery.domain.activity.model.req.ActivityInfoLimitPageReq;
import com.lottery.domain.activity.model.vo.ActivityVO;
import com.lottery.interfaces.ops.ActivityOpsController;
import com.lottery.interfaces.ops.OpsResources;
import com.lottery.interfaces.security.SecurityConfiguration;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import jakarta.servlet.Filter;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ActivityOpsTest {

    private static final String PASSWORD = "test-operator-passphrase";

    @Test
    void whenDisabledConsoleRoutesAndAssetsAreClosed() throws Exception {
        try (AnnotationConfigWebApplicationContext context = start(false)) {
            MockMvc mvc = client(context);
            mvc.perform(get("/ops/")).andExpect(status().isForbidden());
            mvc.perform(get("/ops/api/activities")).andExpect(status().isForbidden());
            mvc.perform(get("/ops/assets/ops.js")).andExpect(status().isForbidden());
            mvc.perform(get("/actuator/health")).andExpect(status().isOk());
            assertEquals(0, context.getBeanNamesForType(ActivityOpsController.class).length);
        }
    }

    @Test
    void whenEnabledConsoleApiAndAssetsRequireAuthentication() throws Exception {
        try (AnnotationConfigWebApplicationContext context = start(true)) {
            MockMvc mvc = client(context);
            mvc.perform(get("/ops")).andExpect(status().isUnauthorized());
            mvc.perform(get("/ops/api/activities").header("Authorization", basic("incorrect")))
                    .andExpect(status().isUnauthorized());
            mvc.perform(get("/ops/assets/ops.js")).andExpect(status().isUnauthorized());
            mvc.perform(get("/actuator/health")).andExpect(status().isOk());
            verifyNoInteractions(context.getBean(IActivityDeployProcess.class));
        }
    }

    @Test
    void authenticatedOperatorCanLoadUiAndItsAssets() throws Exception {
        try (AnnotationConfigWebApplicationContext context = start(true)) {
            MockMvc mvc = client(context);
            mvc.perform(get("/ops").header("Authorization", basic(PASSWORD)))
                    .andExpect(redirectedUrl("/ops/"));
            mvc.perform(get("/ops/").header("Authorization", basic(PASSWORD)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                    .andExpect(content().string(containsString("Lottery")));
            mvc.perform(get("/ops/assets/ops.js").header("Authorization", basic(PASSWORD)))
                    .andExpect(status().isOk()).andExpect(content().string(containsString("api/activities")));
        }
    }

    @Test
    void mapsCombinedFiltersAndKeepsLargeActivityIdsExact() throws Exception {
        try (AnnotationConfigWebApplicationContext context = start(true)) {
            IActivityDeployProcess activities = context.getBean(IActivityDeployProcess.class);
            ActivityVO row = new ActivityVO();
            row.setActivityId(9007199254740993L);
            row.setActivityName("Tirage d'été");
            row.setCreator("Équipe marketing");
            when(activities.queryActivityInfoLimitPage(any()))
                    .thenReturn(new ActivityInfoLimitPageRich(41L, Collections.singletonList(row)));

            client(context).perform(get("/ops/api/activities")
                            .header("Authorization", basic(PASSWORD))
                            .param("activityId", "9007199254740993").param("activityName", " Tirage d'été ")
                            .param("creator", "Équipe marketing").param("page", "2").param("size", "20"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(41))
                    .andExpect(jsonPath("$.rows[0].activityId").value("9007199254740993"));

            ArgumentCaptor<ActivityInfoLimitPageReq> req = ArgumentCaptor.forClass(ActivityInfoLimitPageReq.class);
            verify(activities).queryActivityInfoLimitPage(req.capture());
            assertEquals(9007199254740993L, req.getValue().getActivityId());
            assertEquals("Tirage d'été", req.getValue().getActivityName());
            assertEquals("Équipe marketing", req.getValue().getCreator());
            assertEquals(20, req.getValue().getPageBegin());
            assertEquals(20, req.getValue().getPageEnd());
        }
    }

    @Test
    void rejectsInvalidPagingBeforeCallingActivities() throws Exception {
        try (AnnotationConfigWebApplicationContext context = start(true)) {
            MockMvc mvc = client(context);
            mvc.perform(get("/ops/api/activities").header("Authorization", basic(PASSWORD)).param("size", "101"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/ops/api/activities").header("Authorization", basic(PASSWORD))
                            .param("size", "100").param("page", "2147483647"))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(context.getBean(IActivityDeployProcess.class));
        }
    }

    private AnnotationConfigWebApplicationContext start(boolean enabled) {
        AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.setEnvironment(new MockEnvironment()
                .withProperty("lottery.ops.enabled", Boolean.toString(enabled))
                .withProperty("lottery.ops.username", "operator")
                .withProperty("lottery.ops.password", PASSWORD)
                .withProperty("lottery.security.jwt-secret", "test-secret-test-secret-test-secret!"));
        context.register(WebConfiguration.class);
        context.refresh();
        return context;
    }

    private MockMvc client(AnnotationConfigWebApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    private String basic(String password) {
        return "Basic " + Base64.getEncoder().encodeToString(("operator:" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfiguration.class, ActivityOpsController.class, OpsResources.class, ExistingController.class})
    static class WebConfiguration {

        @Bean
        IActivityDeployProcess activities() {
            return mock(IActivityDeployProcess.class);
        }
    }

    @RestController
    static class ExistingController {

        @GetMapping("/actuator/health")
        String health() {
            return "UP";
        }
    }
}
