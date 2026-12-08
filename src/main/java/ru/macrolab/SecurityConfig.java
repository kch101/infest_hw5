package ru.macrolab;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.web.cors.*;

@Configuration
public class SecurityConfig {
    @Bean
    SecurityFilterChain security(HttpSecurity http, ClientRegistrationRepository clients,
                                 @Value("${app.origin}") String origin) throws Exception {
        var logout = new OidcClientInitiatedLogoutSuccessHandler(clients);
        logout.setPostLogoutRedirectUri(origin + "/");
        var requests = new DefaultOAuth2AuthorizationRequestResolver(clients, "/oauth2/authorization");
        requests.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        http.cors(c -> c.configurationSource(cors(origin)))
            // CSRF remains enabled for every mutating request, including logout.
            .authorizeHttpRequests(a -> a
                .requestMatchers("/", "/styles.css", "/app.js", "/fonts/**", "/error", "/login", "/oauth2/**", "/login/**").permitAll()
                .requestMatchers("/admin/**", "/api/admin/**").hasRole("admin")
                .requestMatchers("/learn/**", "/dashboard", "/api/**").hasAnyRole("user", "admin")
                .anyRequest().denyAll())
            .oauth2Login(o -> o.loginPage("/login").defaultSuccessUrl("/dashboard", true)
                .authorizationEndpoint(a -> a.authorizationRequestResolver(requests))
                .userInfoEndpoint(u -> u.userAuthoritiesMapper(roleMapper())))
            .logout(l -> l.logoutSuccessHandler(logout).invalidateHttpSession(true).clearAuthentication(true)
                .deleteCookies("__Host-MACROLAB"))
            .sessionManagement(s -> s.sessionFixation(f -> f.changeSessionId()))
            .headers(h -> h.contentSecurityPolicy(c -> c.policyDirectives(
                "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'"))
                .referrerPolicy(r -> r.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
            .exceptionHandling(e -> e.authenticationEntryPoint((request, response, ex) -> {
                if (request.getRequestURI().startsWith("/api/")) response.sendError(401);
                else new LoginUrlAuthenticationEntryPoint("/login").commence(request, response, ex);
            }));
        return http.build();
    }

    @Bean
    GrantedAuthoritiesMapper roleMapper() {
        return authorities -> {
            Set<GrantedAuthority> mapped = new HashSet<>(authorities);
            for (GrantedAuthority authority : authorities) {
                if (authority instanceof OidcUserAuthority oidc) {
                    Object claim = oidc.getIdToken().getClaims().get("realm_access");
                    if (claim instanceof Map<?, ?> access && access.get("roles") instanceof Collection<?> roles) {
                        for (Object role : roles) {
                            if (Set.of("user", "admin").contains(role))
                                mapped.add(new SimpleGrantedAuthority("ROLE_" + role));
                        }
                    }
                }
            }
            return mapped;
        };
    }

    @Bean
    CorsConfigurationSource cors(@Value("${app.origin}") String origin) {
        var config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(origin));
        config.setAllowedMethods(List.of(HttpMethod.GET.name(), HttpMethod.POST.name(), HttpMethod.OPTIONS.name()));
        config.setAllowedHeaders(List.of("Content-Type", "X-CSRF-TOKEN"));
        config.setAllowCredentials(true);
        config.setMaxAge(600L);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
