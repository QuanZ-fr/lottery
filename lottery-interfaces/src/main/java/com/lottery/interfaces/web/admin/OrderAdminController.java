package com.lottery.interfaces.web.admin;

import com.lottery.application.award.OrderAdminService;
import com.lottery.domain.award.GrantState;
import com.lottery.domain.award.OrderView;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Orders waiting for an operator: prizes of manual grants, and prizes that automatic delivery gave up on (for
 * example the provider no longer knows the award). Needs the {@code lottery-admin} role.
 */
@RestController
@RequestMapping("/api/v1/admin/orders")
@Tag(name = "Order administration")
@SecurityRequirement(name = "bearer")
public class OrderAdminController {

    private static final String ORDER_ID = "[1-9][0-9]{0,18}";
    private static final String ORDER_ID_OR_ZERO = "0|" + ORDER_ID;
    private static final int MAX_PAGE_SIZE = 200;

    private final OrderAdminService orders;

    public OrderAdminController(OrderAdminService orders) {
        this.orders = orders;
    }

    @GetMapping("/held")
    @Operation(summary = "List orders held for an operator, by order id; pass nextAfter as after for the next page")
    public HeldPage held(
            @RequestParam(defaultValue = "0") @Pattern(regexp = ORDER_ID_OR_ZERO) String after,
            @RequestParam(defaultValue = "50") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        List<OrderView> orders = this.orders.held(orderNumber(after), size);
        String nextAfter =
                orders.size() < size ? null : String.valueOf(orders.getLast().orderId());
        return new HeldPage(orders.stream().map(OrderResponse::of).toList(), nextAfter);
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "Find one order of a user, held or not")
    public OrderResponse find(
            @PathVariable @Pattern(regexp = ORDER_ID) String orderId,
            @RequestParam @NotBlank @Size(max = 64) String userId) {
        return OrderResponse.of(orders.find(userId, orderNumber(orderId)));
    }

    @PostMapping("/release")
    @Operation(summary = "Give a held order back to automatic delivery and send it now")
    public ResponseEntity<Void> release(
            @Valid @RequestBody ReleaseOrderRequest request, @AuthenticationPrincipal Jwt operator) {
        orders.release(request.userId(), orderNumber(request.orderId()), operator.getSubject());
        return ResponseEntity.accepted().build();
    }

    private static long orderNumber(String orderId) {
        try {
            return Long.parseLong(orderId);
        } catch (NumberFormatException e) {
            throw new LotteryException(ErrorCode.INVALID_REQUEST, "Order id out of range");
        }
    }

    /** The order id is a string: JavaScript clients cannot hold every 64-bit id as a number. */
    public record ReleaseOrderRequest(
            @NotBlank @Size(max = 64) String userId,
            @NotBlank @Pattern(regexp = ORDER_ID) String orderId) {}

    /** {@code nextAfter} is null on the last page. */
    public record HeldPage(List<OrderResponse> items, String nextAfter) {}

    public record OrderResponse(
            String orderId,
            String userId,
            String awardId,
            String awardType,
            String awardName,
            GrantState grantState,
            int deliveryResends) {

        static OrderResponse of(OrderView order) {
            return new OrderResponse(
                    String.valueOf(order.orderId()),
                    order.userId(),
                    order.awardId(),
                    order.awardType(),
                    order.awardName(),
                    order.grantState(),
                    order.deliveryResends());
        }
    }
}
