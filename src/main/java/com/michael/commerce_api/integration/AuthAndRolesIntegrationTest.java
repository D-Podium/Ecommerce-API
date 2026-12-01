package com.michael.commerce.integration;

import static org.assertj.core.api.Assertions.assertThat;

class AuthAndRolesIntegrationTest extends IntegrationTestSupport {

    @Test
    void register_neverExposesPasswordHash_andRejectsDuplicateEmail() throws Exception {
        String email = uniqueEmail("ada");
        Map<String, String> body = Map.of("fullName", "Ada Obi", "email", email, "password", PASSWORD);

        MockHttpServletResponse first = call(HttpMethod.POST, "/api/auth/register", null, null, body);
        assertThat(first.getStatus()).isEqualTo(201);
        JsonNode created = json(first);
        assertThat(created.get("role").asText()).isEqualTo("CUSTOMER");
        assertThat(created.has("passwordHash")).isFalse();
        assertThat(created.has("password")).isFalse();

        MockHttpServletResponse second = call(HttpMethod.POST, "/api/auth/register", null, null, body);
        assertThat(second.getStatus()).isEqualTo(409);
    }

    @Test
    void register_invalidBody_returnsFieldLevelErrors() throws Exception {
        MockHttpServletResponse res = call(HttpMethod.POST, "/api/auth/register", null, null,
                Map.of("fullName", "", "email", "not-an-email", "password", "123"));

        assertThat(res.getStatus()).isEqualTo(400);
        JsonNode details = json(res).get("details");
        assertThat(details.has("fullName")).isTrue();
        assertThat(details.has("email")).isTrue();
        assertThat(details.has("password")).isTrue();
    }

    @Test
    void login_withWrongPassword_returns401() throws Exception {
        String email = uniqueEmail("ada");
        registerAndLogin(email);

        MockHttpServletResponse res = call(HttpMethod.POST, "/api/auth/login", null, null,
                Map.of("email", email, "password", "WrongPassword1!"));

        assertThat(res.getStatus()).isEqualTo(401);
    }

    @Test
    void endpoints_enforceAuthenticationAndRoles() throws Exception {
        String customer = registerAndLogin(uniqueEmail("ada"));
        String admin = createAdminAndLogin();
        Map<String, Object> product = Map.of("name", "Role Test Item", "description", "x",
                "price", new BigDecimal("10.00"), "stockQuantity", 1);

        assertThat(call(HttpMethod.GET, "/api/users/me", null, null, null).getStatus()).isEqualTo(401);
        assertThat(call(HttpMethod.GET, "/api/users/me", customer, null, null).getStatus()).isEqualTo(200);
        assertThat(call(HttpMethod.GET, "/api/products", null, null, null).getStatus()).isEqualTo(200);
        assertThat(call(HttpMethod.POST, "/api/products", null, null, product).getStatus()).isEqualTo(401);
        assertThat(call(HttpMethod.POST, "/api/products", customer, null, product).getStatus()).isEqualTo(403);
        assertThat(call(HttpMethod.POST, "/api/products", admin, null, product).getStatus()).isEqualTo(201);
        assertThat(call(HttpMethod.GET, "/api/orders/all", customer, null, null).getStatus()).isEqualTo(403);
    }

    @Test
    void unknownRoute_returnsJson404_notA500() throws Exception {
        String token = registerAndLogin(uniqueEmail("ada"));

        MockHttpServletResponse res = call(HttpMethod.GET, "/api/does-not-exist", token, null, null);

        assertThat(res.getStatus()).isEqualTo(404);
    }
}