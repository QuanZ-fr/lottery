package com.lottery.interfaces.web.admin;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lottery.application.award.OrderAdminService;
import com.lottery.domain.award.GrantState;
import com.lottery.domain.award.OrderView;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.infrastructure.cache.RedisRateLimiter;
import com.lottery.interfaces.security.SecurityConfiguration;
import com.lottery.interfaces.web.TestTokens;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = OrderAdminController.class, properties = "lottery.security.jwt-secret=" + TestTokens.SECRET)
@Import(SecurityConfiguration.class)
class OrderAdminControllerTest {

    private static final String ADMIN = TestTokens.withRoles("nora", "lottery-admin");
    private static final long ORDER = 4_611_686_018_427_388_001L;

    @Autowired
    MockMvc mvc;

    @MockitoBean
    OrderAdminService orders;

    @MockitoBean
    RedisRateLimiter limiter;

    @Test
    void pagesHeldOrdersByOrderId() throws Exception {
        when(orders.held(0, 1)).thenReturn(List.of(held(ORDER)));
        when(orders.held(ORDER, 1)).thenReturn(List.of());

        mvc.perform(get("/api/v1/admin/orders/held?size=1").header("Authorization", ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].orderId").value(String.valueOf(ORDER)))
                .andExpect(jsonPath("$.items[0].awardType").value("COUPON"))
                .andExpect(jsonPath("$.nextAfter").value(String.valueOf(ORDER)));
        mvc.perform(get("/api/v1/admin/orders/held?size=1&after=" + ORDER).header("Authorization", ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextAfter").doesNotExist());
        mvc.perform(get("/api/v1/admin/orders/held?size=500").header("Authorization", ADMIN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void findsOneOrderOfAUser() throws Exception {
        when(orders.find("alice", ORDER)).thenReturn(held(ORDER));

        mvc.perform(get("/api/v1/admin/orders/" + ORDER + "?userId=alice").header("Authorization", ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grantState").value("HELD"))
                .andExpect(jsonPath("$.deliveryResends").value(5));
    }

    private static OrderView held(long orderId) {
        return new OrderView(orderId, "alice", "S-1", "Voucher", "COUPON", GrantState.HELD, 5);
    }

    @Test
    void releasesAHeldOrderInTheOperatorsName() throws Exception {
        mvc.perform(release("{\"userId\": \"alice\", \"orderId\": \"" + ORDER + "\"}"))
                .andExpect(status().isAccepted());

        verify(orders).release("alice", ORDER, "nora");
    }

    @Test
    void refusesAnOrderThatIsNotHeld() throws Exception {
        doThrow(new LotteryException(ErrorCode.ORDER_NOT_HELD, "The user has no held order"))
                .when(orders)
                .release(anyString(), anyLong(), anyString());

        mvc.perform(release("{\"userId\": \"alice\", \"orderId\": \"" + ORDER + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_HELD"));
    }

    @Test
    void rejectsOrderIdsThatAreNotPositive64BitNumbers() throws Exception {
        mvc.perform(release("{\"userId\": \"alice\", \"orderId\": \"9999999999999999999\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(release("{\"userId\": \"alice\", \"orderId\": \"-1\"}")).andExpect(status().isBadRequest());
        verifyNoInteractions(orders);
    }

    @Test
    void needsTheAdminRole() throws Exception {
        mvc.perform(get("/api/v1/admin/orders/held").header("Authorization", TestTokens.withRoles("alice")))
                .andExpect(status().isForbidden());
    }

    private static org.springframework.test.web.servlet.RequestBuilder release(String body) {
        return post("/api/v1/admin/orders/release")
                .header("Authorization", ADMIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }
}
