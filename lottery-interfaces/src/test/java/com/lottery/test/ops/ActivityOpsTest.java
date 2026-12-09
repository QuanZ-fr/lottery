package com.lottery.test.ops;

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

import com.lottery.application.activity.ActivityAdminService;
import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivitySearch;
import com.lottery.domain.activity.ActivityState;
import com.lottery.domain.shared.Page;
import com.lottery.interfaces.ops.ActivityOpsController;
import com.lottery.interfaces.ops.OpsResources;
import com.lottery.interfaces.security.SecurityConfiguration;
import com.lottery.interfaces.web.support.ApiExceptionHandler;
import jakarta.servlet.Filter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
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
            verifyNoInteractions(context.getBean(ActivityAdminService.class));
        }
    }

    @Test
    void authenticatedOperatorCanLoadUiAndItsAssets() throws Exception {
        try (AnnotationConfigWebApplicationContext context = start(true)) {
            MockMvc mvc = client(context);
            mvc.perform(get("/ops").header("Authorization", basic(PASSWORD))).andExpect(redirectedUrl("/ops/"));
            mvc.perform(get("/ops/").header("Authorization", basic(PASSWORD)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                    .andExpect(content().string(containsString("Lottery")));
            mvc.perform(get("/ops/assets/ops.js").header("Authorization", basic(PASSWORD)))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("api/activities")));
        }
    }

    @Test
    void mapsCombinedFiltersAndKeepsLargeActivityIdsExact() throws Exception {
        try (AnnotationConfigWebApplicationContext context = start(true)) {
            ActivityAdminService activities = context.getBean(ActivityAdminService.class);
            Activity row = new Activity(
                    9007199254740993L,
                    "Tirage d'été",
                    "",
                    LocalDateTime.of(2027, 7, 1, 0, 0),
                    LocalDateTime.of(2027, 8, 31, 0, 0),
                    100,
                    80,
                    1,
                    1L,
                    ActivityState.RUNNING,
                    "Équipe marketing");
            when(activities.search(any())).thenReturn(new Page<>(41L, List.of(row)));

            client(context)
                    .perform(get("/ops/api/activities")
                            .header("Authorization", basic(PASSWORD))
                            .param("activityId", "9007199254740993")
                            .param("activityName", " Tirage d'été ")
                            .param("creator", "Équipe marketing")
                            .param("page", "2")
                            .param("size", "20"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(41))
                    .andExpect(jsonPath("$.rows[0].activityId").value("9007199254740993"))
                    .andExpect(jsonPath("$.rows[0].state").value(5));

            ArgumentCaptor<ActivitySearch> search = ArgumentCaptor.forClass(ActivitySearch.class);
            verify(activities).search(search.capture());
            assertEquals(
                    new ActivitySearch(9007199254740993L, "Tirage d'été", "Équipe marketing", 2, 20),
                    search.getValue());
        }
    }

    @Test
    void rejectsInvalidPagingBeforeCallingActivities() throws Exception {
        try (AnnotationConfigWebApplicationContext context = start(true)) {
            MockMvc mvc = client(context);
            mvc.perform(get("/ops/api/activities")
                            .header("Authorization", basic(PASSWORD))
                            .param("size", "101"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/ops/api/activities")
                            .header("Authorization", basic(PASSWORD))
                            .param("page", "0"))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(context.getBean(ActivityAdminService.class));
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
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    private String basic(String password) {
        return "Basic " + Base64.getEncoder().encodeToString(("operator:" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Configuration
    @EnableWebMvc
    @Import({
        SecurityConfiguration.class,
        ActivityOpsController.class,
        OpsResources.class,
        ApiExceptionHandler.class,
        ExistingController.class
    })
    static class WebConfiguration {

        @Bean
        ActivityAdminService activities() {
            return mock(ActivityAdminService.class);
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
