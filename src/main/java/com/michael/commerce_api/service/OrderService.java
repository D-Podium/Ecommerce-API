package com.michael.commerce.service;

@Service
@RequiredArgsConstructor
public class OrderService {

    private static final int MAX_PAGE_SIZE = 50;

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    @Transactional
    public OrderResponse placeOrder(String email, CreateOrderRequest request) {
        User user = findUser(email);

        // merge duplicate lines for the same product; TreeMap keeps ids sorted (lock ordering)
        Map<Long, Integer> requested = new TreeMap<>();
        for (OrderItemRequest line : request.items()) {
            requested.merge(line.productId(), line.quantity(), Integer::sum);
        }

        List<Product> products = productRepository.findByProductIdInOrderByProductIdAsc(requested.keySet());
        if (products.size() != requested.size()) {
            throw new ResourceNotFoundException("One or more products do not exist");
        }

        Order order = new Order();
        order.setUser(user);
        order.setStatus(OrderStatus.PENDING);

        BigDecimal total = BigDecimal.ZERO;
        for (Product product : products) {
            int qty = requested.get(product.getProductId());
            if (product.getStockQuantity() < qty) {
                throw new InsufficientStockException("Insufficient stock for '" + product.getName()
                        + "'. Available: " + product.getStockQuantity());
            }
            product.setStockQuantity(product.getStockQuantity() - qty);

            OrderItem item = new OrderItem();
            item.setProduct(product);
            item.setQuantity(qty);
            item.setUnitPrice(product.getPrice());
            order.addItem(item);

            total = total.add(product.getPrice().multiply(BigDecimal.valueOf(qty)));
        }
        order.setTotalAmount(total);

        return OrderResponse.from(orderRepository.save(order));
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> myOrders(String email, int page, int size) {
        User user = findUser(email);
        return PageResponse.from(orderRepository
                .findByUser_UserId(user.getUserId(), pageable(page, size))
                .map(OrderResponse::from));
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> allOrders(int page, int size) {
        return PageResponse.from(orderRepository.findAll(pageable(page, size)).map(OrderResponse::from));
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(Long orderId, String email, boolean admin) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id " + orderId));
        assertCanAccess(order, email, admin);
        return OrderResponse.from(order);
    }

    @Transactional
    public OrderResponse cancel(Long orderId, String email, boolean admin) {
        Order order = orderRepository.findWithLockByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id " + orderId));
        assertCanAccess(order, email, admin);
        transition(order, OrderStatus.CANCELLED);

        Map<Long, Integer> toRestore = new TreeMap<>();
        for (OrderItem item : order.getItems()) {
            toRestore.merge(item.getProduct().getProductId(), item.getQuantity(), Integer::sum);
        }
        for (Product product : productRepository.findByProductIdInOrderByProductIdAsc(toRestore.keySet())) {
            product.setStockQuantity(product.getStockQuantity() + toRestore.get(product.getProductId()));
        }
        return OrderResponse.from(order);
    }

    @Transactional
    public OrderResponse cancel(Long orderId, String email, boolean admin) {
        Order order = orderRepository.findWithLockByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id " + orderId));
        assertCanAccess(order, email, admin);

        boolean wasPaid = order.getStatus() == OrderStatus.PAID;
        transition(order, OrderStatus.CANCELLED);

        Map<Long, Integer> toRestore = new TreeMap<>();
        for (OrderItem item : order.getItems()) {
            toRestore.merge(item.getProduct().getProductId(), item.getQuantity(), Integer::sum);
        }
        for (Product product : productRepository.findByProductIdInOrderByProductIdAsc(toRestore.keySet())) {
            product.setStockQuantity(product.getStockQuantity() + toRestore.get(product.getProductId()));
        }

        if (wasPaid) {
            walletService.refundOrder(order);
        }
        return OrderResponse.from(order);
    }

    private void assertCanAccess(Order order, String email, boolean admin) {
        if (!admin && !order.getUser().getEmail().equals(email)) {
            // 404 rather than 403, so we don't reveal that someone else's order id exists
            throw new ResourceNotFoundException("Order not found with id " + order.getOrderId());
        }
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Pageable pageable(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}