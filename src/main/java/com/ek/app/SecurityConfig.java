package com.ek.app;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import com.ek.app.security.JwtAuthenticationFilter;
import com.ek.app.security.RestAuthenticationEntryPoint;

/**
 * 
 */
@EnableWebSecurity
@Configuration
public class SecurityConfig {

    @Bean
        SecurityFilterChain securityFilterChain(
                        HttpSecurity http,
                        JwtAuthenticationFilter jwtAuthenticationFilter,
                        RestAuthenticationEntryPoint restAuthenticationEntryPoint) throws Exception {
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers(
                        "/error",
                        "/swagger/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                        "/v3/api-docs/**",
                        "/api-docs/**",
                        "/api/auth/login",
                        "/api/auth/google", "/api/auth/google/config",
                        "/api/agent/**", // the print app signs in with its own client id and secret (see AgentTokens)
                        "/mcp", "/mcp/**") // MCP server checks its own X-MCP-Key header
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/api/products/**").hasAnyRole("ADMIN", "OPERATION_MANAGER")
                .requestMatchers(HttpMethod.POST, "/api/products/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/products/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/customers/**").hasAnyRole("ADMIN", "OPERATION_MANAGER")
                .requestMatchers(HttpMethod.POST, "/api/customers/**").hasRole("ADMIN")
                .requestMatchers("/api/stock-in/**", "/api/daily-operations/**", "/api/end-of-day-operations/**").hasAnyRole("ADMIN", "OPERATION_MANAGER")
                .requestMatchers("/api/inventory/**").hasAnyRole("ADMIN", "OPERATION_MANAGER")
                .requestMatchers("/api/stock-movements/**").hasAnyRole("ADMIN", "OPERATION_MANAGER")
                .requestMatchers(HttpMethod.POST, "/api/sales-orders/**").hasAnyRole("ADMIN", "FIELD_SALES_EXECUTIVE")
                .requestMatchers(HttpMethod.GET, "/api/sales-orders/**").hasAnyRole("ADMIN", "FIELD_SALES_EXECUTIVE")
                .requestMatchers("/api/payments/**").hasAnyRole("ADMIN", "FIELD_SALES_EXECUTIVE")
                .requestMatchers("/api/commission/**").hasAnyRole("ADMIN", "FIELD_SALES_EXECUTIVE")
                .requestMatchers("/api/pnl/**", "/api/account/**", "/api/autolabel/**").hasAnyRole("ADMIN", "SELLER")
                .requestMatchers("/api/**").hasRole("ADMIN")
                .anyRequest().authenticated())
                                .csrf(AbstractHttpConfigurer::disable)
                                .formLogin(AbstractHttpConfigurer::disable)
                                .httpBasic(AbstractHttpConfigurer::disable)
                                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                                .exceptionHandling(ex -> ex.authenticationEntryPoint(restAuthenticationEntryPoint))
                                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

        @Bean
        AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
                return configuration.getAuthenticationManager();
        }

    /**
     * The built-in staff logins first, then sellers who signed in with Google (they have an account row and
     * no password, so password login can never work for them).
     *
     * The admin login comes from staff.admin.username / staff.admin.password (defaults suit a developer's laptop).
     * The two older staff logins (gm, arif) exist only while staff.legacy-users is true; the cloud profile turns them off.
     */
    @Bean
    public UserDetailsService users(
            com.ek.app.account.AccountRepository accounts,
            @org.springframework.beans.factory.annotation.Value("${staff.admin.username:admin@nexo.com}") String adminUser,
            @org.springframework.beans.factory.annotation.Value("${staff.admin.password:admin123}") String adminPassword,
            @org.springframework.beans.factory.annotation.Value("${staff.legacy-users:true}") boolean legacyUsers) {
        java.util.List<org.springframework.security.core.userdetails.UserDetails> staffUsers = new java.util.ArrayList<>();
        staffUsers.add(org.springframework.security.core.userdetails.User.withUsername(adminUser.trim().toLowerCase(java.util.Locale.ROOT))
                .password("{noop}" + adminPassword)
                .roles("ADMIN")
                .build());
        if (legacyUsers) {
            staffUsers.add(org.springframework.security.core.userdetails.User.withUsername("gm")
                    .password("{noop}Earendel@54321")
                    .roles("OPERATION_MANAGER")
                    .build());
            staffUsers.add(org.springframework.security.core.userdetails.User.withUsername("arif@earendelkids.com")
                    .password("{noop}admin123")
                    .roles("OPERATION_MANAGER", "FIELD_SALES_EXECUTIVE")
                    .build());
        }
        InMemoryUserDetailsManager staff = new InMemoryUserDetailsManager(staffUsers);
        return username -> {
            try {
                return staff.loadUserByUsername(username);
            } catch (org.springframework.security.core.userdetails.UsernameNotFoundException notStaff) {
                com.ek.app.account.Account a = accounts.findByEmailIgnoreCase(username == null ? "" : username.trim())
                        .orElseThrow(() -> notStaff);
                return org.springframework.security.core.userdetails.User.withUsername(a.getEmail())
                        .password("{noop}" + java.util.UUID.randomUUID())
                        .roles(a.getRole())
                        .build();
            }
        };
    }

}
