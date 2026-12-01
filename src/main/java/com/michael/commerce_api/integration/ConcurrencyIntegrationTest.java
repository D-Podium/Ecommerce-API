package com.michael.commerce.integration;

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrencyIntegrationTest extends IntegrationTestSupport {

    @Test
    void lastItemRace_onlyOneBuyerWins_andStockNeverGoesNegative() throws Exception {
        String admin = createAdminAndLogin();
        String ada = registerAndLogin(uniqueEmail("ada"));
        String bob = registerAndLogin(uniqueEmail("bob"));
        long productId = createProduct(admin, "Last One Left", "1000.00", 1);

        List<Integer> statuses = runConcurrently(List.of(
                () -> placeOrder(ada, productId, 1).getStatus(),
                () -> placeOrder(bob, productId, 1).getStatus()));

        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(stockOf(productId)).isEqualTo(0);
    }

    @Test
    void doubleClick_sameIdempotencyKey_chargesExactlyOnce() throws Exception {
        String admin = createAdminAndLogin();
        String ada = registerAndLogin(uniqueEmail("ada"));
        long productId = createProduct(admin, "Double Click Item", "2000.00", 5);
        fundWallet(ada, "fund-race-0001", "10000.00");
        long orderId = json(placeOrder(ada, productId, 1)).get("orderId").asLong();

        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            tasks.add(() -> pay(ada, orderId, "pay-race-same-key").getStatus());
        }
        List<Integer> statuses = runConcurrently(tasks);

        assertThat(statuses).containsOnly(200);
        assertThat(balanceOf(ada)).isEqualByComparingTo("8000.00");
        JsonNode history = json(call(HttpMethod.GET, "/api/wallet/transactions", ada, null, null));
        assertThat(history.get("totalElements").asInt()).isEqualTo(2);   // one FUND + one DEBIT
    }

    @Test
    void parallelPayments_withDifferentKeys_stillChargeExactlyOnce() throws Exception {
        String admin = createAdminAndLogin();
        String ada = registerAndLogin(uniqueEmail("ada"));
        long productId = createProduct(admin, "Parallel Pay Item", "2000.00", 5);
        fundWallet(ada, "fund-race-0002", "10000.00");
        long orderId = json(placeOrder(ada, productId, 1)).get("orderId").asLong();

        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String key = "pay-race-diff-" + i;
            tasks.add(() -> pay(ada, orderId, key).getStatus());
        }
        List<Integer> statuses = runConcurrently(tasks);

        assertThat(statuses.stream().filter(s -> s == 200).count()).isEqualTo(1);
        assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(3);
        assertThat(balanceOf(ada)).isEqualByComparingTo("8000.00");
    }
}