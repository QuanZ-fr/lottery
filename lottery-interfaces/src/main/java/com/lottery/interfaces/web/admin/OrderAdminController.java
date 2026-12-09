package com.lottery.interfaces.web.admin;

import com.lottery.application.award.OrderAdminService;
import com.lottery.domain.award.AwardType;
import com.lottery.domain.award.Invoice;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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

    private final OrderAdminService orders;

    public OrderAdminController(OrderAdminService orders) {
        this.orders = orders;
    }

    @GetMapping("/held")
    @Operation(summary = "List orders held for an operator (at most 100)")
    public List<HeldOrderResponse> held() {
        return orders.held().stream().map(HeldOrderResponse::of).toList();
    }

    @PostMapping("/release")
    @Operation(summary = "Give a held order back to automatic delivery and send it now")
    public ResponseEntity<Void> release(
            @Valid @RequestBody ReleaseOrderRequest request, @AuthenticationPrincipal Jwt operator) {
        orders.release(request.userId(), request.orderNumber(), operator.getSubject());
        return ResponseEntity.accepted().build();
    }

    /** The order id is a string: JavaScript clients cannot hold every 64-bit id as a number. */
    public record ReleaseOrderRequest(
            @NotBlank @Size(max = 64) String userId,
            @NotBlank @Pattern(regexp = "[1-9][0-9]{0,18}") String orderId) {

        long orderNumber() {
            try {
                return Long.parseLong(orderId);
            } catch (NumberFormatException e) {
                throw new LotteryException(ErrorCode.INVALID_REQUEST, "Order id out of range");
            }
        }
    }

    public record HeldOrderResponse(
            String orderId, String userId, String awardId, AwardType awardType, String awardName) {

        static HeldOrderResponse of(Invoice invoice) {
            return new HeldOrderResponse(
                    String.valueOf(invoice.orderId()),
                    invoice.userId(),
                    invoice.awardId(),
                    invoice.awardType(),
                    invoice.awardName());
        }
    }
}
