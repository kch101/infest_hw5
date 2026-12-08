package ru.macrolab;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

@Configuration
public class OidcClientConfig {
    @Bean
    ClientRegistrationRepository clients(@Value("${app.origin}") String origin,
        @Value("${spring.security.oauth2.client.registration.keycloak.client-secret}") String secret) {
        String external = origin + "/auth/realms/macrolab";
        String internal = "http://keycloak:8080/auth/realms/macrolab/protocol/openid-connect";
        // Explicit endpoints avoid circular startup discovery through the mTLS proxy.
        // issuerUri is retained: Spring still validates the issuer in signed ID tokens.
        return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("keycloak")
            .clientId("macrolab-web").clientSecret(secret)
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri(origin + "/login/oauth2/code/keycloak").scope("openid", "profile")
            .issuerUri(external)
            .authorizationUri(external + "/protocol/openid-connect/auth")
            .tokenUri(internal + "/token").jwkSetUri(internal + "/certs")
            .userInfoUri(internal + "/userinfo").userNameAttributeName("sub")
            .providerConfigurationMetadata(Map.of("end_session_endpoint", external + "/protocol/openid-connect/logout"))
            .clientName("MacroLab").build());
    }
}
