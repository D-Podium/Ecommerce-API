package com.michael.commerce.controller;

@RestController
@RequestMapping("/api/wallet")
@RequiredArgsConstructor

@PostMapping("/{id}/pay")
@PreAuthorize("hasRole('CUSTOMER')")

@PreAuthorize("hasRole('CUSTOMER')")
public class WalletController {

    private final WalletService walletService;

    @GetMapping
    public WalletResponse balance(@AuthenticationPrincipal UserDetails principal) {
        return walletService.getWallet(principal.getUsername());
    }

    @PostMapping("/fund")
    public TransactionResponse fund(@AuthenticationPrincipal UserDetails principal,
                                    @RequestHeader("Idempotency-Key") String idempotencyKey,
                                    @Valid @RequestBody FundWalletRequest request) {
        return walletService.fund(principal.getUsername(), idempotencyKey, request.amount());
    }

    @GetMapping("/transactions")
    public PageResponse<TransactionResponse> transactions(@AuthenticationPrincipal UserDetails principal,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "10") int size) {
        return walletService.history(principal.getUsername(), page, size);
    }
    public PaymentResponse pay(@AuthenticationPrincipal UserDetails principal,
                           @PathVariable Long id,
                           @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return paymentService.payOrder(principal.getUsername(), id, idempotencyKey);
    }
    public record RegisterRequest(
            @Schema(example = "Ada Obi") @NotBlank @Size(max = 100) String fullName,
            @Schema(example = "ada@example.com") @NotBlank @Email @Size(max = 150) String email,
            @Schema(example = "Passw0rd!23") @NotBlank @Size(min = 8, max = 72) String password
    ) {}
}


