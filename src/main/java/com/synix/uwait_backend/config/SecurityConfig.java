package com.synix.uwait_backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Value("${cors.allowed-origins:http://localhost:5173,http://localhost:3000,https://*.qshopn.com,https://qshopn.com}")
    private String corsAllowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(AbstractHttpConfigurer::disable)

                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)

                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )

                .authorizeHttpRequests(auth -> auth

                        // Only a signed-in admin may create another admin.
                        // Must stay ABOVE the public "/auth/**" rule: the first matching rule wins.
                        .requestMatchers("/auth/admin/register").hasRole("ADMIN")

                        // PUBLIC
                        .requestMatchers(
                                "/",
                                "/error",
                                "/favicon.ico",
                                "/actuator/health",
                                "/ping", // light answer for uptime monitors: it never touches the database
                                "/auth/**",
                                "/api/auth/**",
                                "/api/public/**",
                                "/api/webhooks/**",
                                "/reviews/**",
                                "/swagger-ui/**",
                                "/v3/api-docs/**",
                                "/swagger-ui.html"

                        ).permitAll()

                        // 🔐 PROTECT THIS
                        .requestMatchers("/auth/me").authenticated()

                        // ADMIN ONLY
                        .requestMatchers("/admin/**", "/api/admin/**", "/cleanup", "/test/**", "/invoice/**", "/mail/**")
                        .hasRole("ADMIN")

                        // SHOP / CLIENT ONLY
                        .requestMatchers("/api/owner/**", "/owner/**", "/shop/onboarding/**")
                        .hasRole("CLIENT")

                        // AUTHENTICATED
                        .requestMatchers("/api/**")
                        .authenticated()

                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            String msg = "Authentication required to access this resource";
                            writeSecurityErrorResponse(request, response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized", msg);
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            String msg = "You do not have permission to access this resource";
                            writeSecurityErrorResponse(request, response, HttpServletResponse.SC_FORBIDDEN, "Forbidden", msg);
                        })
                )

                .addFilterBefore(jwtTokenValidator(), BasicAuthenticationFilter.class);

        return http.build();
    }

    private void writeSecurityErrorResponse(
            jakarta.servlet.http.HttpServletRequest request,
            HttpServletResponse response,
            int status,
            String error,
            String message
    ) throws java.io.IOException {
        String correlationId = MDC.get(LoggingFilter.MDC_CORRELATION_KEY);
        if (correlationId == null || correlationId.isBlank()) {
            Object attr = request.getAttribute(LoggingFilter.CORRELATION_ATTR);
            correlationId = attr != null ? attr.toString() : UUID.randomUUID().toString();
        }
        String timestamp = LocalDateTime.now(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        request.setAttribute("ERROR_MESSAGE", message);
        response.setHeader(LoggingFilter.CORRELATION_HEADER, correlationId);
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(String.format(
                "{\"error\":\"%s\",\"message\":\"%s\",\"status\":%d,\"correlationId\":\"%s\",\"timestamp\":\"%s\",\"path\":\"%s\"}",
                error, message, status, correlationId, timestamp, request.getRequestURI()
        ));
    }

    // ✅ THIS IS THE KEY FIX
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("JWT based auth only");
        };
    }

    @Bean
    public JwtTokenValidator jwtTokenValidator() {
        return new JwtTokenValidator();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration configuration = new CorsConfiguration();

        List<String> originPatterns = Arrays.stream(corsAllowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
        configuration.setAllowedOriginPatterns(originPatterns);

        configuration.setAllowCredentials(true);

        configuration.setAllowedMethods(List.of(
                "GET","POST","PUT","DELETE","PATCH","OPTIONS"
        ));

        configuration.setAllowedHeaders(List.of(
                "Authorization","Content-Type","Accept","Origin",
                // the order tracking page sends this after the OTP check; without it the browser refuses the call
                "X-Order-Token"
        ));

        configuration.setExposedHeaders(List.of("Authorization"));

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        return source;
    }
}
