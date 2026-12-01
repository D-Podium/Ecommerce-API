package com.michael.commerce.integration;

import static org.assertj.core.api.Assertions.assertThat;

class OrderAndPaymentFlowIntegrationTest extends IntegrationTestSupport {

    @Test
    void fullFlow_fund_order_pay_replay_cancel_refund() throws Exception {
        String admin = createAdminAndLogin();
        String ada = registerAndLogin(uniqueEmail("ada"));
        long productId = createProduct(admin, "Flow Phone", "1000.00", 10);

        fundWallet(ada, "fund-flow-0001", "5000.00");

        MockHttpServletResponse placed = placeOrder(ada, productId, 2);
        assertThat(placed.getStatus()).isEqualTo(201);
        JsonNode order = json(placed);
        long orderId = order.get("orderId").asLong();
        assertThat(order.get("totalAmount").decimalValue()).isEqualByComparingTo("2000.00");
        assertThat(stockOf(productId)).isEqualTo(8);

        MockHttpServletResponse paid = pay(ada, orderId, "pay-flow-0001");
        assertThat(paid.getStatus()).isEqualTo(200);
        assertThat(json(paid).get("order").get("status").asText()).isEqualTo("PAID");
        long debitId = json(paid).get("transaction").get("transactionId").asLong();
        assertThat(balanceOf(ada)).isEqualByComparingTo("3000.00");

        // the double-click: same key again must return the same transaction and not charge twice
        MockHttpServletResponse replay = pay(ada, orderId, "pay-flow-0001");
        assertThat(replay.getStatus()).isEqualTo(200);
        assertThat(json(replay).get("transaction").get("transactionId").asLong()).isEqualTo(debitId);
        assertThat(balanceOf(ada)).isEqualByComparingTo("3000.00");

        // cancelling a paid order restores stock and refunds the wallet
        MockHttpServletResponse cancelled = call(HttpMethod.POST, "/api/orders/" + orderId + "/cancel", ada, null, null);
        assertThat(cancelled.getStatus()).isEqualTo(200);
        assertThat(json(cancelled).get("status").asText()).isEqualTo("CANCELLED");
        assertThat(stockOf(productId)).isEqualTo(10);
        assertThat(balanceOf(ada)).isEqualByComparingTo("5000.00");

        // ledger tells the whole story: FUND, DEBIT, REFUND, newest first
        JsonNode history = json(call(HttpMethod.GET, "/api/wallet/transactions", ada, null, null));
        assertThat(history.get("totalElements").asInt()).isEqualTo(3);
        assertThat(history.get("content").get(0).get("type").asText()).isEqualTo("REFUND");
        assertThat(history.get("content").get(1).get("type").asText()).isEqualTo("DEBIT");
        assertThat(history.get("content").get(2).get("type").asText()).isEqualTo("FUND");

        // a second cancel must not refund again
        assertThat(call(HttpMethod.POST, "/api/orders/" + orderId + "/cancel", ada, null, null).getStatus())
                .isEqualTo(409);
        assertThat(balanceOf(ada)).isEqualByComparingTo("5000.00");
    }

    @Test
    void payWithoutEnoughMoney_returns402_andOrderStaysPending() throws Exception {
        String admin = createAdminAndLogin();
        String bob = registerAndLogin(uniqueEmail("bob"));
        long productId = createProduct(admin, "Pricey Item", "9000.00", 3);

        long orderId = json(placeOrder(bob, productId, 1)).get("orderId").asLong();
        MockHttpServletResponse res = pay(bob, orderId, "pay-poor-0001");

        assertThat(res.getStatus()).isEqualTo(402);
        JsonNode order = json(call(HttpMethod.GET, "/api/orders/" + orderId, bob, null, null));
        assertThat(order.get("status").asText()).isEqualTo("PENDING");
        assertThat(balanceOf(bob)).isEqualByComparingTo("0.00");
    }

    @Test
    void orderTotal_isCalculatedOnServer_clientPricesAreIgnored() throws Exception {
        String admin = createAdminAndLogin();
        String ada = registerAndLogin(uniqueEmail("ada"));
        long productId = createProduct(admin, "Honest Price Item", "500.00", 5);

        MockHttpServletResponse res = call(HttpMethod.POST, "/api/orders", ada, null,
                Map.of("totalAmount", 1,
                        "items", List.of(Map.of("productId", productId, "quantity", 2, "unitPrice", 1))));

        assertThat(res.getStatus()).isEqualTo(201);
        assertThat(json(res).get("totalAmount").decimalValue()).isEqualByComparingTo("1000.00");
    }

    @Test
    void customer_cannotReadOrPayAnotherCustomersOrder() throws Exception {
        String admin = createAdminAndLogin();
        String ada = registerAndLogin(uniqueEmail("ada"));
        String bob = registerAndLogin(uniqueEmail("bob"));
        long productId = createProduct(admin, "Private Order Item", "100.00", 5);
        long adaOrder = json(placeOrder(ada, productId, 1)).get("orderId").asLong();

        assertThat(call(HttpMethod.GET, "/api/orders/" + adaOrder, bob, null, null).getStatus()).isEqualTo(404);
        assertThat(pay(bob, adaOrder, "pay-steal-0001").getStatus()).isEqualTo(404);
        assertThat(call(HttpMethod.GET, "/api/orders/" + adaOrder, admin, null, null).getStatus()).isEqualTo(200);
    }
}