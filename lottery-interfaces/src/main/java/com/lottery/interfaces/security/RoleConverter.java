package com.lottery.interfaces.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/**
 * Reads roles from a {@code roles} claim or from Keycloak's {@code realm_access.roles}, plus the standard scopes.
 * A role {@code lottery-admin} becomes the authority {@code ROLE_LOTTERY_ADMIN}.
 */
class RoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private final JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
        roles(jwt)
                .forEach(role -> authorities.add(new SimpleGrantedAuthority(
                        "ROLE_" + role.toUpperCase(Locale.ROOT).replace('-', '_'))));
        return authorities;
    }

    private static List<String> roles(Jwt jwt) {
        List<String> roles = new ArrayList<>();
        if (jwt.getClaimAsStringList("roles") != null) {
            roles.addAll(jwt.getClaimAsStringList("roles"));
        }
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess != null && realmAccess.get("roles") instanceof Collection<?> realmRoles) {
            realmRoles.forEach(role -> roles.add(String.valueOf(role)));
        }
        return roles;
    }
}
