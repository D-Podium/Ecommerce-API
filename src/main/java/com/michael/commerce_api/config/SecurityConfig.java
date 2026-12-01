package com.michael.commerce.config;

@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/auth/**", "/api/ping").permitAll()
                .anyRequest().authenticated())
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) ->
                        writeJson(res, 401, "Unauthorized", "Authentication is required"))
                .accessDeniedHandler((req, res, ex) ->
                        writeJson(res, 403, "Forbidden", "You do not have permission to do this")))
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    private static void writeJson(HttpServletResponse res, int status, String error, String message)
            throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter().write("{\"status\":" + status + ",\"error\":\"" + error
                + "\",\"message\":\"" + message + "\"}");
    }

    

    // @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    // public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
    //     return build(HttpStatus.BAD_REQUEST, "Invalid value for parameter '" + ex.getName() + "'", null);
    // }

    // @ExceptionHandler(DataIntegrityViolationException.class)
    // public ResponseEntity<ErrorResponse> handleIntegrity(DataIntegrityViolationException ex) {
    //     log.warn("Data integrity violation", ex);
    //     return build(HttpStatus.CONFLICT, "This operation conflicts with existing data", null);
    // }

    // @ExceptionHandler(NoResourceFoundException.class)
    // public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex) {
    //     return build(HttpStatus.NOT_FOUND, "Resource not found", null);
    // }

    // @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    // public ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
    //     return build(HttpStatus.METHOD_NOT_ALLOWED, "HTTP method not supported for this endpoint", null);
    // }

    // @ExceptionHandler({InsufficientStockException.class, InvalidOrderStateException.class})
    // public ResponseEntity<ErrorResponse> handleBusinessConflict(RuntimeException ex) {
    //     return build(HttpStatus.CONFLICT, ex.getMessage(), null);
    // }

    // @ExceptionHandler(PessimisticLockingFailureException.class)
    // public ResponseEntity<ErrorResponse> handleLockFailure(PessimisticLockingFailureException ex) {
    //     log.warn("Lock acquisition failed", ex);
    //     return build(HttpStatus.CONFLICT, "The system is busy, please retry", null);
    // }


    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<ErrorResponse> handleConcurrency(ConcurrencyFailureException ex) {
        log.warn("Concurrency failure", ex);
        return build(HttpStatus.CONFLICT, "The system is busy, please retry", null);
    }

    @ExceptionHandler(InsufficientFundsException.class)
    public ResponseEntity<ErrorResponse> handleInsufficientFunds(InsufficientFundsException ex) {
        return build(HttpStatus.PAYMENT_REQUIRED, ex.getMessage(), null);
    }

    @ExceptionHandler(IdempotencyKeyReuseException.class)
    public ResponseEntity<ErrorResponse> handleKeyReuse(IdempotencyKeyReuseException ex) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage(), null);
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), null);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ErrorResponse> handleMissingHeader(MissingRequestHeaderException ex) {
        return build(HttpStatus.BAD_REQUEST, "Missing required header '" + ex.getHeaderName() + "'", null);
    }
    .authorizeHttpRequests(auth -> auth
    .requestMatchers("/api/auth/**", "/actuator/health", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
    .anyRequest().authenticated())
}



    package com.michael.commerce.dto.request;

    public record FundWalletRequest(
            @NotNull @DecimalMin("100.00") @DecimalMax("1000000.00") @Digits(integer = 7, fraction = 2)
            BigDecimal amount
    ) {}

    package com.michael.commerce.dto.response;

    public record WalletResponse(Long walletId, BigDecimal balance) {
        public static WalletResponse from(Wallet w) {
            return new WalletResponse(w.getWalletId(), w.getBalance());
        }
    }

    package com.michael.commerce.dto.response;

    public record TransactionResponse(Long transactionId, TransactionType type, BigDecimal amount,
                                    BigDecimal balanceAfter, Long orderId, String reference,
                                    LocalDateTime createdAt) {
        public static TransactionResponse from(WalletTransaction t) {
            return new TransactionResponse(t.getTransactionId(), t.getType(), t.getAmount(),
                    t.getBalanceAfter(), t.getOrder() == null ? null : t.getOrder().getOrderId(),
                    t.getReference(), t.getCreatedAt());
        }
    }

    package com.michael.commerce.dto.response;

    public record PaymentResponse(OrderResponse order, TransactionResponse transaction) {}