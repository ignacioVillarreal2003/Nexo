package com.nexo.authentication.api.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexo.authentication.domain.dto.response.ErrorResponse;
import com.nexo.authentication.domain.exception.ErrorCode;
import com.nexo.authentication.domain.util.RequestContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import java.time.Instant;
import com.nexo.authentication.application.security.CustomUserDetails;
import com.nexo.authentication.application.security.JsonWebTokenService;
import com.nexo.authentication.infrastructure.service.TokenBlacklistService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class JsonWebTokenAuthenticationFilter extends OncePerRequestFilter {

    public static final String USER_ID_MDC_KEY = "userId";

    private static final String BEARER_PREFIX = "Bearer ";

    private final JsonWebTokenService jsonWebTokenService;
    private final TokenBlacklistService tokenBlacklistService;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (!StringUtils.hasText(header) || !header.startsWith(BEARER_PREFIX)
                || SecurityContextHolder.getContext().getAuthentication() != null) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(BEARER_PREFIX.length());
        try {
            Claims claims = jsonWebTokenService.parseAndValidate(token);
            String type = claims.get(JsonWebTokenService.CLAIM_TYPE, String.class);
            if (!isRevoked(claims, type)) {
                CustomUserDetails principal = switch (type == null ? "" : type) {
                    case JsonWebTokenService.TYPE_ACCESS -> userPrincipal(claims);
                    case JsonWebTokenService.TYPE_SERVICE -> servicePrincipal(claims);
                    default -> null;
                };
                if (principal != null) {
                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                    MDC.put(USER_ID_MDC_KEY, claims.getSubject());
                }
            }
        } catch (JwtException | IllegalArgumentException | NullPointerException e) {
            log.debug("Rejected access token: {}", e.getMessage());
            SecurityContextHolder.clearContext();
        } catch (TokenBlacklistService.RevocationCheckUnavailableException e) {
            SecurityContextHolder.clearContext();
            unavailable(request, response);
            return;
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(USER_ID_MDC_KEY);
        }
    }

    private boolean isRevoked(Claims claims, String type) {
        boolean user = JsonWebTokenService.TYPE_ACCESS.equals(type);
        String sessionId = user ? claims.get(JsonWebTokenService.CLAIM_SESSION_ID, String.class) : null;
        return tokenBlacklistService.isRevoked(claims.getId(),
                sessionId == null ? null : UUID.fromString(sessionId),
                user ? UUID.fromString(claims.getSubject()) : null,
                claims.getIssuedAt() == null ? null : claims.getIssuedAt().toInstant());
    }

    private void unavailable(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ErrorResponse.builder()
                .timestamp(Instant.now())
                .status(HttpStatus.SERVICE_UNAVAILABLE.value())
                .code(ErrorCode.SERVICE_UNAVAILABLE.name())
                .message("Authentication is temporarily unavailable. Please retry.")
                .path(request.getRequestURI())
                .requestId(MDC.get(RequestContext.REQUEST_ID_MDC_KEY))
                .build());
    }

    private CustomUserDetails userPrincipal(Claims claims) {
        return CustomUserDetails.fromJsonWebToken(
                UUID.fromString(claims.getSubject()),
                claims.get(JsonWebTokenService.CLAIM_EMAIL, String.class),
                UUID.fromString(claims.get(JsonWebTokenService.CLAIM_SESSION_ID, String.class)),
                userAuthorities(claims));
    }

    private CustomUserDetails servicePrincipal(Claims claims) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_SERVICE"));
        if (claims.get(JsonWebTokenService.CLAIM_SCOPES) instanceof List<?> scopes) {
            scopes.forEach(scope -> authorities.add(new SimpleGrantedAuthority(String.valueOf(scope))));
        }
        return CustomUserDetails.fromJsonWebToken(
                UUID.fromString(claims.getSubject()),
                "service:" + claims.get(JsonWebTokenService.CLAIM_CLIENT_NAME, String.class),
                null,
                authorities);
    }

    private List<GrantedAuthority> userAuthorities(Claims claims) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        if (claims.get(JsonWebTokenService.CLAIM_ROLES) instanceof List<?> roleList) {
            roleList.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
        }
        if (claims.get(JsonWebTokenService.CLAIM_PERMISSIONS) instanceof List<?> permissionList) {
            permissionList.forEach(permission ->
                    authorities.add(new SimpleGrantedAuthority(String.valueOf(permission))));
        }
        return authorities;
    }
}
