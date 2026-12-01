package com.michael.commerce.integration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class IntegrationTestSupport {

    protected static final String PASSWORD = "Passw0rd!23";

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    protected String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    protected MockHttpServletResponse call(HttpMethod method, String url, String token,
                                           String idempotencyKey, Object body) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(method, url);
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (idempotencyKey != null) request.header("Idempotency-Key", idempotencyKey);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(request).andReturn().getResponse();
    }

    protected JsonNode json(MockHttpServletResponse response) throws Exception {
        return objectMapper.readTree(response.getContentAsString());
    }

    protected String registerAndLogin(String email) throws Exception {
        MockHttpServletResponse registered = call(HttpMethod.POST, "/api/auth/register", null, null,
                Map.of("fullName", "Test User", "email", email, "password", PASSWORD));
        assertThat(registered.getStatus()).isEqualTo(201);
        return login(email);
    }

    protected String login(String email) throws Exception {
        MockHttpServletResponse res = call(HttpMethod.POST, "/api/auth/login", null, null,
                Map.of("email", email, "password", PASSWORD));
        assertThat(res.getStatus()).isEqualTo(200);
        return json(res).get("token").asText();
    }

    /** Registration can only create CUSTOMERs, so tests insert an admin straight into the database. */
    protected String createAdminAndLogin() throws Exception {
        String email = uniqueEmail("admin");
        userRepository.save(User.builder()
                .fullName("Test Admin").email(email)
                .passwordHash(passwordEncoder.encode(PASSWORD)).role(Role.ADMIN).build());
        return login(email);
    }

    protected long createProduct(String adminToken, String name, String price, int stock) throws Exception {
        MockHttpServletResponse res = call(HttpMethod.POST, "/api/products", adminToken, null,
                Map.of("name", name, "description", "test product",
                        "price", new BigDecimal(price), "stockQuantity", stock));
        assertThat(res.getStatus()).isEqualTo(201);
        return json(res).get("productId").asLong();
    }

    protected MockHttpServletResponse placeOrder(String token, long productId, int quantity) throws Exception {
        return call(HttpMethod.POST, "/api/orders", token, null,
                Map.of("items", List.of(Map.of("productId", productId, "quantity", quantity))));
    }

    protected void fundWallet(String token, String key, String amount) throws Exception {
        MockHttpServletResponse res = call(HttpMethod.POST, "/api/wallet/fund", token, key,
                Map.of("amount", new BigDecimal(amount)));
        assertThat(res.getStatus()).isEqualTo(200);
    }

    protected MockHttpServletResponse pay(String token, long orderId, String key) throws Exception {
        return call(HttpMethod.POST, "/api/orders/" + orderId + "/pay", token, key, null);
    }

    protected BigDecimal balanceOf(String token) throws Exception {
        return json(call(HttpMethod.GET, "/api/wallet", token, null, null)).get("balance").decimalValue();
    }

    protected int stockOf(long productId) throws Exception {
        return json(call(HttpMethod.GET, "/api/products/" + productId, null, null, null))
                .get("stockQuantity").asInt();
    }

    /** Starts all tasks at the same instant and returns their HTTP statuses. */
    protected List<Integer> runConcurrently(List<Callable<Integer>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> task : tasks) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return task.call();
            }));
        }
        ready.await();
        go.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> future : futures) {
            statuses.add(future.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return statuses;
    }
}