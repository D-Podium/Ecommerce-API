package com.michael.commerce.service;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final WalletTransactionRepository transactionRepository;
    private final WalletService walletService;

    @Transactional
    public PaymentResponse payOrder(String email, Long orderId, String rawKey) {
        String key = IdempotencyKeys.require(rawKey);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        // Lock order first, then wallet. Every code path uses this order, so no deadlocks.
        Order order = orderRepository.findWithLockByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id " + orderId));
        if (!order.getUser().getUserId().equals(user.getUserId())) {
            throw new ResourceNotFoundException("Order not found with id " + orderId);
        }
        Wallet wallet = walletService.lockWallet(user);

        Optional<WalletTransaction> previous = transactionRepository.findByIdempotencyKey(key);
        if (previous.isPresent()) {
            WalletTransaction tx = previous.get();
            boolean sameRequest = tx.getType() == TransactionType.DEBIT
                    && tx.getWallet().getWalletId().equals(wallet.getWalletId())
                    && tx.getOrder() != null
                    && tx.getOrder().getOrderId().equals(orderId);
            if (!sameRequest) {
                throw new IdempotencyKeyReuseException();
            }
            return new PaymentResponse(OrderResponse.from(order), TransactionResponse.from(tx));
        }

        if (order.getStatus() != OrderStatus.PENDING) {
            throw new InvalidOrderStateException(
                    "Only PENDING orders can be paid. Current status: " + order.getStatus());
        }

        wallet.debit(order.getTotalAmount());
        WalletTransaction tx = transactionRepository.save(WalletTransaction.builder()
                .wallet(wallet)
                .order(order)
                .type(TransactionType.DEBIT)
                .amount(order.getTotalAmount())
                .balanceAfter(wallet.getBalance())
                .idempotencyKey(key)
                .reference("WALLET-PAY-" + orderId)
                .build());
        order.setStatus(OrderStatus.PAID);

        log.info("Order paid, orderId={}, transactionId={}", orderId, tx.getTransactionId());
        return new PaymentResponse(OrderResponse.from(order), TransactionResponse.from(tx));
    }
}