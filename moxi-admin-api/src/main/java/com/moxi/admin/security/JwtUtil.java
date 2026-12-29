package com.moxi.admin.security;

import com.moxi.system.entity.SysUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * 后台登录令牌。
 *
 * <p>令牌里带 roleCode：过滤器据此还原权限，不必为了判角色再查一次库。
 * 但「账号是否还启用」不能信令牌——停用后旧令牌仍在有效期内，
 * 所以过滤器每轮会回查一次用户状态，见 {@link JwtAuthenticationFilter}。
 */
@Component
public class JwtUtil {
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_UID = "uid";

    private final SecretKey key;
    private final long expirationMs;

    public JwtUtil(@Value("${jwt.secret}") String secret,
                   @Value("${jwt.expiration-ms}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String generate(SysUser user) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(user.getUsername())
                .claim(CLAIM_ROLE, user.getRoleCode())
                .claim(CLAIM_UID, user.getId())
                .issuedAt(new Date(now))
                .expiration(new Date(now + expirationMs))
                .signWith(key)
                .compact();
    }

    /** 令牌内容。roleCode 可能为 null（历史令牌没有这个 claim）。 */
    public TokenUser parse(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build()
                .parseSignedClaims(token).getPayload();
        return new TokenUser(claims.getSubject(),
                claims.get(CLAIM_ROLE, String.class),
                claims.get(CLAIM_UID, Long.class));
    }

    public record TokenUser(String username, String roleCode, Long userId) {
    }
}
