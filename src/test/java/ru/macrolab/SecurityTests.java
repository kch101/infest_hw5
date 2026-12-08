package ru.macrolab;

import java.util.*;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(WebController.class)
@Import({SecurityConfig.class, Lessons.class, SecurityTests.Clients.class})
class SecurityTests {
    @Autowired MockMvc mvc;
    @Autowired SecurityConfig security;
    @MockitoBean LearningStore store;

    @TestConfiguration
    static class Clients {
        @Bean ClientRegistrationRepository clients() {
            return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("keycloak")
                .clientId("macrolab-web").clientSecret("test-only")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("https://localhost:8443/login/oauth2/code/keycloak").scope("openid", "profile")
                .authorizationUri("https://localhost:8443/auth/authorize")
                .tokenUri("http://keycloak/token").jwkSetUri("http://keycloak/certs")
                .userInfoUri("http://keycloak/userinfo").userNameAttributeName("sub").build());
        }
    }
    @Test void landingIsPublicButApiRequiresLogin() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/dashboard")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }
    @Test void userCannotReadAdminPageOrApi() throws Exception {
        mvc.perform(get("/dashboard").with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_user"))))
            .andExpect(status().isOk());
        mvc.perform(get("/admin").with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_user"))))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/stats").with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_user"))))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/stats").with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_admin"))))
            .andExpect(status().isOk());
    }
    @Test void csrfProtectsAnswersAndLogout() throws Exception {
        var user = oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_user"));
        mvc.perform(post("/learn/gdp/answer").param("answer", "1").with(user)).andExpect(status().isForbidden());
        verify(store, never()).complete(anyString(), anyString());
        mvc.perform(post("/learn/gdp/answer").param("answer", "0").with(user).with(csrf())).andExpect(status().isOk());
        verify(store, never()).complete(anyString(), anyString());
        mvc.perform(post("/learn/gdp/answer").param("answer", "1").with(user).with(csrf())).andExpect(status().isOk());
        verify(store).complete("user", "gdp");
        mvc.perform(post("/logout").with(user)).andExpect(status().isForbidden());
    }
    @Test void arbitraryProgressAndOutOfBoundsAnswersAreRejected() throws Exception {
        var user = oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_user"));
        mvc.perform(post("/learn/gdp/answer").param("answer", "9").with(user).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(post("/learn/unknown/answer").param("answer", "1").with(user).with(csrf())).andExpect(status().isNotFound());
        verify(store, never()).complete(anyString(), anyString());
    }
    @Test void corsOnlyAllowsConfiguredOrigin() throws Exception {
        mvc.perform(options("/api/me").header("Origin", "https://evil.example")
            .header("Access-Control-Request-Method", "GET")).andExpect(status().isForbidden());
        mvc.perform(options("/api/me").header("Origin", "https://localhost:8443")
            .header("Access-Control-Request-Method", "GET"))
            .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "https://localhost:8443"))
            .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }
    @Test void roleMapperOnlyAcceptsKnownRolesFromIdToken() {
        var token = new OidcIdToken("test", Instant.now(), Instant.now().plusSeconds(300),
            Map.of("sub", "test-user", "realm_access", Map.of("roles", List.of("user", "admin", "superuser"))));
        var mapped = security.roleMapper().mapAuthorities(List.of(new OidcUserAuthority(token)));
        assertTrue(mapped.contains(new SimpleGrantedAuthority("ROLE_admin")));
        assertTrue(mapped.contains(new SimpleGrantedAuthority("ROLE_user")));
        assertFalse(mapped.contains(new SimpleGrantedAuthority("ROLE_superuser")));
    }
    @Test void oidcUsesStateAndPkce() throws Exception {
        var response = mvc.perform(get("/oauth2/authorization/keycloak")).andExpect(status().is3xxRedirection()).andReturn().getResponse();
        String location = response.getHeader("Location");
        assertNotNull(location);
        assertTrue(location.contains("state="));
        assertTrue(location.contains("nonce="));
        assertTrue(location.contains("code_challenge="));
        assertTrue(location.contains("code_challenge_method=S256"));
    }
}
