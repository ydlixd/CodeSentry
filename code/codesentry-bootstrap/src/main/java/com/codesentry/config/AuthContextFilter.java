package com.codesentry.config;

import com.codesentry.common.api.TraceIds;
import com.codesentry.service.security.JwtService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * 请求过滤器：为每个请求生成 traceId，并尝试解析 Authorization 中的 JWT 写入用户上下文。
 * 解析失败不在此处拦截，交由安全链决定是否放行（匿名接口允许无令牌）。
 */
@Component
@Order(1)
public class AuthContextFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    public AuthContextFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String traceId = request.getHeader("X-Trace-Id");
        if (traceId == null || traceId.isBlank()) {
            TraceIds.next();
        } else {
            TraceIds.set(traceId);
        }
        TraceIds.set(request.getHeader("X-Trace-Id") == null ? TraceIds.current() : traceId);

        String header = request.getHeader("Authorization");
        boolean authenticated = false;
        if (header != null && header.startsWith("Bearer ")) {
            try {
                Claims claims = jwtService.parse(header.substring(7));
                if ("access".equals(claims.get("typ"))) {
                    Long userId = Long.valueOf(claims.getSubject());
                    String username = String.valueOf(claims.get("username"));
                    String displayName = String.valueOf(claims.get("displayName"));
                    Set<String> roles = jwtService.rolesOf(claims);
                    com.codesentry.common.security.UserContext.UserPrincipal principal =
                            new com.codesentry.common.security.UserContext.UserPrincipal(
                                    userId, username, displayName, roles, Set.of());
                    com.codesentry.common.security.UserContext.set(principal);

                    // 同步写入 Spring Security 上下文，否则 .authenticated() 仍会拒绝请求
                    java.util.List<org.springframework.security.core.GrantedAuthority> authorities =
                            roles.stream()
                                 .map(r -> (org.springframework.security.core.GrantedAuthority)
                                         new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + r))
                                 .toList();
                    org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                            new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                                    principal, null, authorities);
                    org.springframework.security.core.context.SecurityContext context =
                            org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(auth);
                    org.springframework.security.core.context.SecurityContextHolder.setContext(context);
                    authenticated = true;
                }
            } catch (RuntimeException ignored) { // codesentry:ignore CS-JAVA-QUALITY-007 CS-JAVA-QUALITY-017 —— 令牌无效时保持匿名是设计意图，由 SecurityConfig 判定是否放行
                // 令牌无效时保持匿名，由 SecurityConfig 判定是否需要认证
            }
        }
        try {
            chain.doFilter(request, response);
        } finally {
            com.codesentry.common.security.UserContext.clear();
            if (authenticated) {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
            TraceIds.clear();
        }
    }
}
