package com.michael.commerce.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletServiceTest {

    @Mock WalletRepository walletRepository;
    @Mock WalletTransactionRepository transactionRepository;
    @Mock UserRepository userRepository;
    @Mock PaymentGateway paymentGateway;
    @InjectMocks WalletService walletService;

    private User ada;
    private Wallet wallet;

    @BeforeEach
    void setUp() {
        ada = User.builder().userId(1L).email("ada@example.com").role(Role.CUSTOMER).build();
        wallet = Wallet.builder().walletId(7L).user(ada).balance(new BigDecimal("1000.00")).build();
    }

    @Test
    void fund_creditsWalletAndWritesLedgerRow() {
        stubWalletLookup();
        when(transactionRepository.findByIdempotencyKey("fund-key-0001")).thenReturn(Optional.empty());
        when(paymentGateway.charge(new BigDecimal("5000.00"))).thenReturn("MOCK-123");
        when(transactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponse response = walletService.fund("ada@example.com", "fund-key-0001", new BigDecimal("5000"));

        assertThat(wallet.getBalance()).isEqualByComparingTo("6000.00");
        assertThat(response.type()).isEqualTo(TransactionType.FUND);
        assertThat(response.balanceAfter()).isEqualByComparingTo("6000.00");
        assertThat(response.reference()).isEqualTo("MOCK-123");
    }

    @Test
    void fund_sameKeyAndAmount_replaysWithoutChargingAgain() {
        stubWalletLookup();
        WalletTransaction existing = WalletTransaction.builder()
                .transactionId(55L).wallet(wallet).type(TransactionType.FUND)
                .amount(new BigDecimal("5000.00")).balanceAfter(new BigDecimal("6000.00"))
                .idempotencyKey("fund-key-0001").build();
        when(transactionRepository.findByIdempotencyKey("fund-key-0001")).thenReturn(Optional.of(existing));

        TransactionResponse response = walletService.fund("ada@example.com", "fund-key-0001", new BigDecimal("5000.00"));

        assertThat(response.transactionId()).isEqualTo(55L);
        assertThat(wallet.getBalance()).isEqualByComparingTo("1000.00");   // unchanged
        verifyNoInteractions(paymentGateway);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void fund_sameKeyDifferentAmount_isRejected() {
        stubWalletLookup();
        WalletTransaction existing = WalletTransaction.builder()
                .transactionId(55L).wallet(wallet).type(TransactionType.FUND)
                .amount(new BigDecimal("5000.00")).idempotencyKey("fund-key-0001").build();
        when(transactionRepository.findByIdempotencyKey("fund-key-0001")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> walletService.fund("ada@example.com", "fund-key-0001", new BigDecimal("7000.00")))
                .isInstanceOf(IdempotencyKeyReuseException.class);
    }

    @Test
    void fund_invalidKey_isRejectedBeforeAnythingHappens() {
        assertThatThrownBy(() -> walletService.fund("ada@example.com", "sys-hack-1234", new BigDecimal("500.00")))
                .isInstanceOf(BadRequestException.class);

        verifyNoInteractions(userRepository, walletRepository, paymentGateway);
    }

    @Test
    void refundOrder_creditsWalletAndRecordsRefundWithSystemKey() {
        when(walletRepository.findWithLockByUser_UserId(1L)).thenReturn(Optional.of(wallet));
        when(transactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        Order order = new Order();
        order.setOrderId(100L);
        order.setUser(ada);
        order.setTotalAmount(new BigDecimal("2000.00"));

        walletService.refundOrder(order);

        ArgumentCaptor<WalletTransaction> captor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(transactionRepository).save(captor.capture());
        assertThat(captor.getValue().getType()).isEqualTo(TransactionType.REFUND);
        assertThat(captor.getValue().getIdempotencyKey()).isEqualTo("sys-refund-order-100");
        assertThat(wallet.getBalance()).isEqualByComparingTo("3000.00");
    }

    private void stubWalletLookup() {
        when(userRepository.findByEmail("ada@example.com")).thenReturn(Optional.of(ada));
        when(walletRepository.findWithLockByUser_UserId(1L)).thenReturn(Optional.of(wallet));
    }
}