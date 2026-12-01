package com.michael.commerce.service;

@Slf4j
@Service
@RequiredArgsConstructor
public class WalletService {

    private static final int MAX_PAGE_SIZE = 50;

    private final WalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final PaymentGateway paymentGateway;

    public Wallet createWallet(User user) {
        return walletRepository.save(Wallet.builder()
                .user(user)
                .balance(BigDecimal.ZERO.setScale(2))
                .build());
    }

    /** Locks the wallet row (SELECT ... FOR UPDATE). Must be called inside a transaction. */
    public Wallet lockWallet(User user) {
        return walletRepository.findWithLockByUser_UserId(user.getUserId())
                .orElseGet(() -> createWallet(user));
    }

    @Transactional
    public WalletResponse getWallet(String email) {
        return WalletResponse.from(readWallet(findUser(email)));
    }

    @Transactional
    public TransactionResponse fund(String email, String rawKey, BigDecimal rawAmount) {
        String key = IdempotencyKeys.require(rawKey);
        BigDecimal amount = rawAmount.setScale(2, RoundingMode.UNNECESSARY);
        Wallet wallet = lockWallet(findUser(email));

        Optional<WalletTransaction> previous = transactionRepository.findByIdempotencyKey(key);
        if (previous.isPresent()) {
            WalletTransaction tx = previous.get();
            boolean sameRequest = tx.getType() == TransactionType.FUND
                    && tx.getWallet().getWalletId().equals(wallet.getWalletId())
                    && tx.getAmount().compareTo(amount) == 0;
            if (!sameRequest) {
                throw new IdempotencyKeyReuseException();
            }
            return TransactionResponse.from(tx);   // replay: no gateway call, no new money
        }

        String reference = paymentGateway.charge(amount);
        wallet.credit(amount);
        WalletTransaction tx = transactionRepository.save(WalletTransaction.builder()
                .wallet(wallet)
                .type(TransactionType.FUND)
                .amount(amount)
                .balanceAfter(wallet.getBalance())
                .idempotencyKey(key)
                .reference(reference)
                .build());
        log.info("Wallet funded, transactionId={}", tx.getTransactionId());
        return TransactionResponse.from(tx);
    }

    @Transactional
    public PageResponse<TransactionResponse> history(String email, int page, int size) {
        Wallet wallet = readWallet(findUser(email));
        Pageable pageable = PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "transactionId"));
        return PageResponse.from(transactionRepository
                .findByWallet_WalletId(wallet.getWalletId(), pageable)
                .map(TransactionResponse::from));
    }

    /** Called by OrderService when a PAID order is cancelled. Joins the caller's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refundOrder(Order order) {
        Wallet wallet = lockWallet(order.getUser());
        wallet.credit(order.getTotalAmount());
        transactionRepository.save(WalletTransaction.builder()
                .wallet(wallet)
                .order(order)
                .type(TransactionType.REFUND)
                .amount(order.getTotalAmount())
                .balanceAfter(wallet.getBalance())
                .idempotencyKey("sys-refund-order-" + order.getOrderId())
                .reference("REFUND-ORDER-" + order.getOrderId())
                .build());
        log.info("Order refunded, orderId={}", order.getOrderId());
    }

    private Wallet readWallet(User user) {
        return walletRepository.findByUser_UserId(user.getUserId())
                .orElseGet(() -> createWallet(user));
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}