package com.synix.uwait_backend.config;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.Date;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Checks the real security rules: only an admin may create an admin. No database is needed. */
@SpringJUnitWebConfig(AdminRegisterSecurityTest.TestApp.class)
class AdminRegisterSecurityTest {

    static {
        System.setProperty("JWT_SECRET", "test-only-secret-test-only-secret-test-only-secret");
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, Addresses.class})
    static class TestApp {
    }

    /** Stand-ins for the real addresses; they always answer "ok" if the request gets through. */
    @RestController
    static class Addresses {
        @PostMapping({"/auth/admin/register", "/auth/admin/login", "/auth/register"})
        String ok() {
            return "ok";
        }
    }

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    private String tokenFor(String authority) {
        return "Bearer " + Jwts.builder()
                .claim("email", "someone@example.com")
                .claim("authorities", authority)
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(JwtConstant.SECRET_KEY.getBytes()))
                .compact();
    }

    @Test
    void aStrangerCannotCreateAnAdmin() throws Exception {
        mvc.perform(post("/auth/admin/register")).andExpect(status().isUnauthorized());
    }

    @Test
    void aShopOwnerCannotCreateAnAdmin() throws Exception {
        mvc.perform(post("/auth/admin/register").header("Authorization", tokenFor("ROLE_CLIENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    void aMadeUpTokenIsRefused() throws Exception {
        mvc.perform(post("/auth/admin/register").header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aSignedInAdminCanCreateAnAdmin() throws Exception {
        mvc.perform(post("/auth/admin/register").header("Authorization", tokenFor("ROLE_ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void adminLoginAndShopSignUpStayOpen() throws Exception {
        mvc.perform(post("/auth/admin/login")).andExpect(status().isOk());
        mvc.perform(post("/auth/register")).andExpect(status().isOk());
    }
}
