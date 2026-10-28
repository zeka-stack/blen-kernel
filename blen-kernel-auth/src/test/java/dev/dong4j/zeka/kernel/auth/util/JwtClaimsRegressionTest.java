package dev.dong4j.zeka.kernel.auth.util;

import dev.dong4j.zeka.kernel.auth.entity.AuthorizationUser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** JWT 数据解析回归：不可变 Claims 构造和公开接口占位值均不能阻断身份模型初始化。 */
class JwtClaimsRegressionTest {
    /** 解码工具只负责读取声明，签名是否可信由认证入口负责。 */
    @Test
    void buildsImmutableClaimsWithoutMutatingThem() {
        String token = Jwts.builder().subject("user")
            .signWith(Keys.hmacShaKeyFor("test-only-012345678901234567890123456789".getBytes(StandardCharsets.UTF_8)))
            .compact();
        assertEquals("user", JwtUtils.getUnsignedClaims(token).getSubject());
        assertThrows(UnsupportedOperationException.class, () -> JwtUtils.getUnsignedClaims(token).put("x", "y"));
    }

    /** 非认证占位值不使用弱密钥签名，AuthorizationUser 必须能够正常实例化。 */
    @Test
    void publicEndpointPlaceholderDoesNotRequireSigningKey() {
        assertNotNull(new AuthorizationUser());
        assertTrue(AuthorizationUser.NOT_REQUIRED_ORIZATION.endsWith("."));
        assertNotNull(JwtUtils.getUnsignedClaims(AuthorizationUser.NOT_REQUIRED_ORIZATION).get("user"));
    }
}
