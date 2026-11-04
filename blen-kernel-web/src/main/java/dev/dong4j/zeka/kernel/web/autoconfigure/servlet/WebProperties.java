package dev.dong4j.zeka.kernel.web.autoconfigure.servlet;

import dev.dong4j.zeka.kernel.common.constant.ConfigKey;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * Web相关配置属性类，管理Web层的各种配置参数
 * 包括全局缓存过滤器、异常过滤器、请求缓存忽略URL等配置
 * 通过配置文件统一管理Web组件的行为，提供灵活的开关控制
 *
 * @author dong4j
 * @version 1.0.0
 * @email "mailto:dong4j@gmail.com"
 * @date 2022.01.06 23:14
 * @since 1.0.0
 */
@Data
@ConfigurationProperties(prefix = WebProperties.PREFIX)
public class WebProperties {
    /** 配置前缀 */
    public static final String PREFIX = ConfigKey.PREFIX + "web";

    /** 启用全局缓存过滤器 */
    private boolean enableGlobalCacheFilter = Boolean.TRUE;
    /** 请求体缓存上限，默认 1 MiB，超限返回 HTTP 413。 */
    private DataSize maxCachedBodySize = DataSize.ofMegabytes(1);
    /** 启用过滤器异常处理器 */
    private boolean enableExceptionFilter = Boolean.TRUE;
    /** 不需要缓存request的URL正则表达式 */
    private String ignoreCacheRequestUrl;
    /** 跨域仅按显式配置开启，不根据部署环境推导浏览器授权。 */
    private Cors cors = new Cors();

    /** Servlet CORS 配置；只有开启过滤器时才要求来源配置有效。 */
    @Data
    public static class Cors {
        /** 默认不注册框架 CORS 过滤器，业务或网关可自行处理跨域。 */
        private boolean enabled;
        /** 浏览器来源白名单，匹配 scheme、host 与 port，不使用来源模式匹配。 */
        private List<String> allowedOrigins = new ArrayList<>();
        /** 只有显式开启且来源明确时，才授权浏览器携带凭据。 */
        private boolean allowCredentials;
    }

    /**
     * 配置绑定时拒绝无界或无法由 Java 字节数组表示的缓存容量。
     *
     * @param maxCachedBodySize 请求体缓存上限
     */
    public void setMaxCachedBodySize(DataSize maxCachedBodySize) {
        if (maxCachedBodySize == null || maxCachedBodySize.toBytes() <= 0
            || maxCachedBodySize.toBytes() >= Integer.MAX_VALUE) {
            throw new IllegalArgumentException("zeka-stack.web.max-cached-body-size must be between 1 and 2147483646 bytes");
        }
        this.maxCachedBodySize = maxCachedBodySize;
    }

}
