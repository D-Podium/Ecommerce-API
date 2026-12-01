package com.michael.commerce.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock OrderRepository orderRepository;
    @Mock ProductRepository productRepository;
    @Mock UserRepository userRepository;
    @Mock WalletService walletService;
    @InjectMocks OrderService orderService;

    private User ada;
    private Product phone;   // 1000.00, stock 10
    private Product cable;   // 250.50, stock 5

    @BeforeEach
    void setUp() {
        ada = User.builder().userId(1L).fullName("Ada Obi").email("ada@example.com").role(Role.CUSTOMER).build();
        phone = Product.builder().productId(1L).name("Phone").price(new BigDecimal("1000.00")).stockQuantity(10).build();
        cable = Product.builder().productId(2L).name("Cable").price(new BigDecimal("250.50")).stockQuantity(5).build();
    }

    @Test
    void placeOrder_calculatesTotalOnServer_andReducesStock() {
        when(userRepository.findByEmail("ada@example.com")).thenReturn(Optional.of(ada));
        when(productRepository.findByProductIdInOrderByProductIdAsc(anyCollection()))
                .thenReturn(List.of(phone, cable));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = orderService.placeOrder("ada@example.com",
                new CreateOrderRequest(List.of(new OrderItemRequest(1L, 2), new OrderItemRequest(2L, 1))));

        assertThat(response.totalAmount()).isEqualByComparingTo("2250.50");   // 2x1000 + 250.50
        assertThat(response.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(response.items()).hasSize(2);
        assertThat(phone.getStockQuantity()).isEqualTo(8);
        assertThat(cable.getStockQuantity()).isEqualTo(4);
    }

    @Test
    void placeOrder_mergesDuplicateLinesForSameProduct() {
        when(userRepository.findByEmail("ada@example.com")).thenReturn(Optional.of(ada));
        when(productRepository.findByProductIdInOrderByProductIdAsc(anyCollection())).thenReturn(List.of(phone));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = orderService.placeOrder("ada@example.com",
                new CreateOrderRequest(List.of(new OrderItemRequest(1L, 1), new OrderItemRequest(1L, 1))));

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).quantity()).isEqualTo(2);
        assertThat(phone.getStockQuantity()).isEqualTo(8);
    }

    @Test
    void placeOrder_notEnoughStock_throwsAndSavesNothing() {
        when(userRepository.findByEmail("ada@example.com")).thenReturn(Optional.of(ada));
        when(productRepository.findByProductIdInOrderByProductIdAsc(anyCollection())).thenReturn(List.of(cable));

        assertThatThrownBy(() -> orderService.placeOrder("ada@example.com",
                new CreateOrderRequest(List.of(new OrderItemRequest(2L, 6)))))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("Available: 5");

        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrder_unknownProduct_throwsNotFound() {
        when(userRepository.findByEmail("ada@example.com")).thenReturn(Optional.of(ada));
        when(productRepository.findByProductIdInOrderByProductIdAsc(anyCollection())).thenReturn(List.of());

        assertThatThrownBy(() -> orderService.placeOrder("ada@example.com",
                new CreateOrderRequest(List.of(new OrderItemRequest(9999L, 1)))))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void cancel_pendingOrder_restoresStock_withoutRefund() {
        Order order = order(OrderStatus.PENDING);
        when(orderRepository.findWithLockByOrderId(100L)).thenReturn(Optional.of(order));
        when(productRepository.findByProductIdInOrderByProductIdAsc(anyCollection())).thenReturn(List.of(phone));

        OrderResponse response = orderService.cancel(100L, "ada@example.com", false);

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(phone.getStockQuantity()).isEqualTo(12);   // 10 + the 2 from the order
        verify(walletService, never()).refundOrder(any());
    }

    @Test
    void cancel_paidOrder_triggersRefund() {
        Order order = order(OrderStatus.PAID);
        when(orderRepository.findWithLockByOrderId(100L)).thenReturn(Optional.of(order));
        when(productRepository.findByProductIdInOrderByProductIdAsc(anyCollection())).thenReturn(List.of(phone));

        orderService.cancel(100L, "ada@example.com", false);

        verify(walletService).refundOrder(order);
    }

    @Test
    void cancel_shippedOrder_isRejected() {
        when(orderRepository.findWithLockByOrderId(100L)).thenReturn(Optional.of(order(OrderStatus.SHIPPED)));

        assertThatThrownBy(() -> orderService.cancel(100L, "ada@example.com", false))
                .isInstanceOf(InvalidOrderStateException.class);
    }

    @Test
    void cancel_someoneElsesOrder_looksLikeNotFound() {
        when(orderRepository.findWithLockByOrderId(100L)).thenReturn(Optional.of(order(OrderStatus.PENDING)));

        assertThatThrownBy(() -> orderService.cancel(100L, "bob@example.com", false))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(productRepository, walletService);
    }

    private Order order(OrderStatus status) {
        Order o = new Order();
        o.setOrderId(100L);
        o.setUser(ada);
        o.setStatus(status);
        o.setTotalAmount(new BigDecimal("2000.00"));
        OrderItem item = new OrderItem();
        item.setProduct(phone);
        item.setQuantity(2);
        item.setUnitPrice(phone.getPrice());
        o.addItem(item);
        return o;
    }
}