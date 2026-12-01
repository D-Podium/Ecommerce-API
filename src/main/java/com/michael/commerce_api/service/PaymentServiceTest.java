package com.michael.commerce.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock OrderRepository orderRepository;
    @Mock UserRepository userRepository;
    @Mock WalletTransactionRepository transactionRepository;
    @Mock WalletService walletService;
    @InjectMocks PaymentService paymentService;

    private static final String KEY = "pay-key-0001";

    private User ada;
    private Wallet wallet;
    private Order order;

    @BeforeEach
    void setUp() {
        ada = User.builder().userId(1L).email("ada@example.com").role(Role.CUSTOMER).build();
        wallet = Wallet.builder().walletId(7L).user(ada).balance(new BigDecimal("5000.00")).build();
        order = new Order();
        order.setOrderId(100L);
        order.setUser(ada);
        order.setStatus(OrderStatus.PENDING);
        order.setTotalAmount(new BigDecimal("2250.50"));
    }

    @Test
    void pay_debitsWallet_writesLedger_andMarksOrderPaid() {
        stubUserOrderAndWallet();
        when(transactionRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(transactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.payOrder("ada@example.com", 100L, KEY);

        assertThat(wallet.getBalance()).isEqualByComparingTo("2749.50");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(response.transaction().type()).isEqualTo(TransactionType.DEBIT);
        assertThat(response.transaction().amount()).isEqualByComparingTo("2250.50");
    }

    @Test
    void pay_sameKeyTwice_returnsOriginalResultAndDoesNotChargeAgain() {
        stubUserOrderAndWallet();
        order.setStatus(OrderStatus.PAID);
        WalletTransaction existing = WalletTransaction.builder()
                .transactionId(55L).wallet(wallet).order(order).type(TransactionType.DEBIT)
                .amount(order.getTotalAmount()).balanceAfter(new BigDecimal("2749.50")).idempotencyKey(KEY).build();
        when(transactionRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(existing));

        PaymentResponse response = paymentService.payOrder("ada@example.com", 100L, KEY);

        assertThat(response.transaction().transactionId()).isEqualTo(55L);
        assertThat(wallet.getBalance()).isEqualByComparingTo("5000.00");   // untouched
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void pay_keyAlreadyUsedForDifferentOrder_isRejected() {
        stubUserOrderAndWallet();
        Order otherOrder = new Order();
        otherOrder.setOrderId(999L);
        WalletTransaction existing = WalletTransaction.builder()
                .transactionId(55L).wallet(wallet).order(otherOrder).type(TransactionType.DEBIT)
                .amount(new BigDecimal("10.00")).idempotencyKey(KEY).build();
        when(transactionRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> paymentService.payOrder("ada@example.com", 100L, KEY))
                .isInstanceOf(IdempotencyKeyReuseException.class);
    }

    @Test
    void pay_insufficientFunds_throws_andOrderStaysPending() {
        stubUserOrderAndWallet();
        wallet = Wallet.builder().walletId(7L).user(ada).balance(new BigDecimal("100.00")).build();
        when(walletService.lockWallet(ada)).thenReturn(wallet);
        when(transactionRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.payOrder("ada@example.com", 100L, KEY))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(wallet.getBalance()).isEqualByComparingTo("100.00");
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void pay_alreadyPaidOrder_withNewKey_isRejected() {
        stubUserOrderAndWallet();
        order.setStatus(OrderStatus.PAID);
        when(transactionRepository.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.payOrder("ada@example.com", 100L, KEY))
                .isInstanceOf(InvalidOrderStateException.class);

        assertThat(wallet.getBalance()).isEqualByComparingTo("5000.00");
    }

    @Test
    void pay_someoneElsesOrder_looksLikeNotFound() {
        User bob = User.builder().userId(2L).email("bob@example.com").build();
        when(userRepository.findByEmail("bob@example.com")).thenReturn(Optional.of(bob));
        when(orderRepository.findWithLockByOrderId(100L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> paymentService.payOrder("bob@example.com", 100L, KEY))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(walletService, transactionRepository);
    }

    @Test
    void pay_malformedKey_isRejectedImmediately() {
        assertThatThrownBy(() -> paymentService.payOrder("ada@example.com", 100L, "short"))
                .isInstanceOf(BadRequestException.class);

        verifyNoInteractions(orderRepository, userRepository, walletService);
    }

    private void stubUserOrderAndWallet() {
        when(userRepository.findByEmail("ada@example.com")).thenReturn(Optional.of(ada));
        when(orderRepository.findWithLockByOrderId(100L)).thenReturn(Optional.of(order));
        when(walletService.lockWallet(ada)).thenReturn(wallet);
    }
}