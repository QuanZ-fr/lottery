package com.lottery.interfaces.web;

import com.lottery.application.process.draw.IActivityDrawProcess;
import com.lottery.application.process.draw.req.DrawProcessReq;
import com.lottery.application.process.draw.res.DrawProcessResult;
import com.lottery.common.Constants.ResponseCode;
import com.lottery.domain.strategy.model.vo.DrawAwardVO;
import com.lottery.interfaces.security.SecurityConfiguration;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DrawControllerTest {

    private static final String SECRET = "test-secret-test-secret-test-secret!";

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private IActivityDrawProcess draws;

    @BeforeEach
    void start() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.setEnvironment(new MockEnvironment().withProperty("lottery.security.jwt-secret", SECRET));
        context.register(WebConfiguration.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        draws = context.getBean(IActivityDrawProcess.class);
    }

    @AfterEach
    void stop() {
        context.close();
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
        DrawAwardVO award = new DrawAwardVO();
        award.setAwardId("3");
        award.setAwardType(1);
        award.setAwardName("Tablet");
        award.setAwardContent("Code");
        when(draws.doDrawProcess(any())).thenReturn(new DrawProcessResult(
                ResponseCode.SUCCESS.getCode(), ResponseCode.SUCCESS.getInfo(), award));

        mvc.perform(post("/api/v1/activities/100001/draws").header("Authorization", bearer("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.won").value(true))
                .andExpect(jsonPath("$.award.awardName").value("Tablet"));

        ArgumentCaptor<DrawProcessReq> request = ArgumentCaptor.forClass(DrawProcessReq.class);
        verify(draws).doDrawProcess(request.capture());
        assertEquals("alice", request.getValue().getuId());
        assertEquals(100001L, request.getValue().getActivityId());
    }

    @Test
    void losingIsANormalOutcome() throws Exception {
        when(draws.doDrawProcess(any())).thenReturn(new DrawProcessResult(
                ResponseCode.LOSING_DRAW.getCode(), ResponseCode.LOSING_DRAW.getInfo()));

        mvc.perform(post("/api/v1/activities/100001/draws").header("Authorization", bearer("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.won").value(false));
    }

    @Test
    void exhaustedStockIsAConflictProblem() throws Exception {
        when(draws.doDrawProcess(any())).thenReturn(new DrawProcessResult(
                ResponseCode.OUT_OF_STOCK.getCode(), ResponseCode.OUT_OF_STOCK.getInfo()));

        mvc.perform(post("/api/v1/activities/100001/draws").header("Authorization", bearer("alice")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("D004"));
    }

    @Test
    void invalidInputIsRejectedBeforeTheDraw() throws Exception {
        mvc.perform(post("/api/v1/activities/0/draws").header("Authorization", bearer("alice")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/draws/quantified").header("Authorization", bearer("alice"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attributes\":{}}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(draws);
    }

    private static String bearer(String user) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder()
                .subject(user).expirationTime(new Date(System.currentTimeMillis() + 60_000)).build());
        jwt.sign(new MACSigner(SECRET.getBytes(StandardCharsets.UTF_8)));
        return "Bearer " + jwt.serialize();
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfiguration.class, DrawController.class, ApiExceptionHandler.class, AwardMapperImpl.class})
    static class WebConfiguration {

        @Bean
        IActivityDrawProcess draws() {
            return mock(IActivityDrawProcess.class);
        }
    }
}
