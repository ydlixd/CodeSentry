package com.codesentry.service.security;

import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * JWT 签发与解析：access token 携带用户与角色，refresh token 只携带用户 ID。
 * 使用 HS256；密钥优先取配置 codesentry.security.jwt-secret，
 * 未配置时由 {@link SecurityKeyService} 在数据目录生成并持久化。
 */
@Component
public class JwtService {

    private final SecretKey key;
    private final long accessTtlSeconds;
    private final long refreshTtlSeconds;
    private final String issuer;

    public JwtService(SecurityKeyService securityKeys,
                      @Value("${codesentry.security.access-ttl-minutes:120}") long accessTtlMinutes,
                      @Value("${codesentry.security.refresh-ttl-days:7}") long refreshTtlDays,
                      @Value("${codesentry.security.issuer:codesentry}") String issuer) {
        this.key = Keys.hmacShaKeyFor(securityKeys.jwtSecret().getBytes(StandardCharsets.UTF_8));
        this.accessTtlSeconds = accessTtlMinutes * 60L;
        this.refreshTtlSeconds = refreshTtlDays * 24L * 3600L;
        this.issuer = issuer;
    }

    public long accessTtlSeconds() {
        return accessTtlSeconds;
    }

    /** 签发访问令牌：roles 写入自定义声明。 */
    public String issueAccessToken(Long userId, String username, String displayName, Set<String> roles) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(issuer)
                .subject(String.valueOf(userId))
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(accessTtlSeconds)))
                .claim("username", username)
                .claim("displayName", displayName)
                .claim("roles", roles == null ? List.of() : List.copyOf(roles))
                .claim("typ", "access")
                .signWith(key)
                .compact();
    }

    /** 签发刷新令牌。 */
    public String issueRefreshToken(Long userId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(issuer)
                .subject(String.valueOf(userId))
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(refreshTtlSeconds)))
                .claim("typ", "refresh")
                .signWith(key)
                .compact();
    }

    /** 解析并校验签名与过期时间，失败抛 CS-IAM-1002。 */
    public Claims parse(String token) {
        try {
            return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        } catch (Exception e) {
            throw new BizException(ErrorCodes.IAM_TOKEN_INVALID, "令牌无效或已过期");
        }
    }

    @SuppressWarnings("unchecked")
    public Set<String> rolesOf(Claims claims) {
        Object v = claims.get("roles");
        if (v instanceof List<?> list) {
            return Set.copyOf(list.stream().map(String::valueOf).toList());
        }
        return Set.of();
    }

    public Map<String, Object> describe(Claims claims) {
        return Map.of(
                "userId", claims.getSubject(),
                "username", String.valueOf(claims.get("username")),
                "expiresAt", claims.getExpiration().toInstant().toString());
    }
}
