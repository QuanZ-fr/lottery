package cn.itedus.lottery.test.ops;

import cn.itedus.lottery.application.process.deploy.IActivityDeployProcess;
import cn.itedus.lottery.domain.activity.model.aggregates.ActivityInfoLimitPageRich;
import cn.itedus.lottery.domain.activity.model.req.ActivityInfoLimitPageReq;
import cn.itedus.lottery.domain.activity.model.vo.ActivityVO;
import cn.itedus.lottery.interfaces.ops.ActivityOpsController;
import cn.itedus.lottery.interfaces.ops.OpsResources;
import cn.itedus.lottery.interfaces.ops.OpsSecurity;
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

import javax.servlet.Filter;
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
    void whenDisabledConsoleRoutesAndAssetsAreAbsent() throws Exception {
        try (AnnotationConfigWebApplicationContext context = start(false)) {
            MockMvc mvc = client(context);
            mvc.perform(get("/ops/")).andExpect(status().isNotFound());
            mvc.perform(get("/ops/api/activities")).andExpect(status().isNotFound());
            mvc.perform(get("/ops/assets/ops.js")).andExpect(status().isNotFound());
            mvc.perform(get("/existing")).andExpect(status().isOk());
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
            mvc.perform(get("/existing")).andExpect(status().isOk());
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
                    .andExpect(content().string(containsString("BigLottery")));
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
            row.setActivityName("积分抽奖");
            row.setCreator("运营组");
            when(activities.queryActivityInfoLimitPage(any()))
                    .thenReturn(new ActivityInfoLimitPageRich(41L, Collections.singletonList(row)));

            client(context).perform(get("/ops/api/activities")
                            .header("Authorization", basic(PASSWORD))
                            .param("activityId", "9007199254740993").param("activityName", " 积分抽奖 ")
                            .param("creator", "运营组").param("page", "2").param("size", "20"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(41))
                    .andExpect(jsonPath("$.rows[0].activityId").value("9007199254740993"));

            ArgumentCaptor<ActivityInfoLimitPageReq> req = ArgumentCaptor.forClass(ActivityInfoLimitPageReq.class);
            verify(activities).queryActivityInfoLimitPage(req.capture());
            assertEquals(9007199254740993L, req.getValue().getActivityId());
            assertEquals("积分抽奖", req.getValue().getActivityName());
            assertEquals("运营组", req.getValue().getCreator());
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
                .withProperty("lottery.ops.password", PASSWORD));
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
    @Import({OpsSecurity.class, ActivityOpsController.class, OpsResources.class, ExistingController.class})
    static class WebConfiguration {

        @Bean
        IActivityDeployProcess activities() {
            return mock(IActivityDeployProcess.class);
        }
    }

    @RestController
    static class ExistingController {

        @GetMapping("/existing")
        String existing() {
            return "existing endpoint";
        }
    }
}
