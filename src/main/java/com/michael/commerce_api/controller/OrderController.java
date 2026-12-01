package com.michael.commerce.controller;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderResponse> place(@AuthenticationPrincipal UserDetails principal,
                                               @Valid @RequestBody CreateOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orderService.placeOrder(principal.getUsername(), request));
    }

    @GetMapping
    public PageResponse<OrderResponse> mine(@AuthenticationPrincipal UserDetails principal,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "10") int size) {
        return orderService.myOrders(principal.getUsername(), page, size);
    }

    @GetMapping("/all")
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<OrderResponse> all(@RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "10") int size) {
        return orderService.allOrders(page, size);
    }

    @GetMapping("/{id}")
    public OrderResponse get(@AuthenticationPrincipal UserDetails principal, @PathVariable Long id) {
        return orderService.getOrder(id, principal.getUsername(), isAdmin(principal));
    }

    @PostMapping("/{id}/cancel")
    public OrderResponse cancel(@AuthenticationPrincipal UserDetails principal, @PathVariable Long id) {
        return orderService.cancel(id, principal.getUsername(), isAdmin(principal));
    }

    @PostMapping("/{id}/ship")
    @PreAuthorize("hasRole('ADMIN')")
    public OrderResponse ship(@PathVariable Long id) {
        return orderService.ship(id);
    }

    private static boolean isAdmin(UserDetails principal) {
        return principal.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    }

    @Operation(summary = "Pay an order from the wallet",
            description = "Debits the wallet and marks the order PAID. Safe to retry: sending the same "
                    + "Idempotency-Key again returns the original result without charging twice.")
    @PostMapping("/{id}/pay")
    @PreAuthorize("hasRole('CUSTOMER')")
    public PaymentResponse pay(@AuthenticationPrincipal UserDetails principal,
                            @PathVariable Long id,
                            @Parameter(description = "Unique per payment attempt, 8-100 characters",
                                    example = "pay-order-0001")
                            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return paymentService.payOrder(principal.getUsername(), id, idempotencyKey);
    }
}