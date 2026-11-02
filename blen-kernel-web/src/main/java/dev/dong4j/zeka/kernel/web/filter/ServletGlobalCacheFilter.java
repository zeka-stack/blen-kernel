package dev.dong4j.zeka.kernel.web.filter;

import dev.dong4j.zeka.kernel.web.support.CacheRequestEnhanceWrapper;
import dev.dong4j.zeka.kernel.web.support.CacheResponseEnhanceWrapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;
import org.springframework.http.MediaType;

/**
 * <p>Description: request 缓存过滤器, 优先级最高 </p>
 *
 * @author dong4j
 * @version 1.0.0
 * @email "mailto:dong4j@gmail.com"
 * @date 2020.01.03 11:51
 * @since 1.0.0
 */
@Slf4j
public class ServletGlobalCacheFilter extends AbstractSkipFilter {
    /** 每个请求最多缓存的正文字节数。 */
    private final int maxCachedBodySize;

    /**
     * Servlet global cache filter
     *
     * @param skipUrl skip url
     * @since 1.0.0
     */
    public ServletGlobalCacheFilter(String skipUrl) {
        this(skipUrl, CacheRequestEnhanceWrapper.DEFAULT_MAX_CACHED_BODY_SIZE);
    }

    /**
     * 配置正文缓存容量，保留原有排除路径机制。
     *
     * @param skipUrl 不缓存的路径
     * @param maxCachedBodySize 最大正文字节数
     */
    public ServletGlobalCacheFilter(String skipUrl, int maxCachedBodySize) {
        super(skipUrl);
        if (maxCachedBodySize <= 0 || maxCachedBodySize == Integer.MAX_VALUE) {
            throw new IllegalArgumentException("zeka-stack.web.max-cached-body-size must be between 1 and 2147483646 bytes");
        }
        this.maxCachedBodySize = maxCachedBodySize;
    }

    /**
     * Do filter internal *
     *
     * @param request  request
     * @param response response
     * @param chain    chain
     * @throws ServletException servlet exception
     * @throws IOException      io exception
     * @since 1.0.0
     */
    @Override
    public void doFilterInternal(@NotNull HttpServletRequest request,
                                 @NotNull HttpServletResponse response,
                                 @NotNull FilterChain chain) throws ServletException, IOException {
        String contentType = request.getContentType();
        // 文件上传和表单由容器解析，提前读取会破坏 multipart/参数绑定并复制大文件。
        if (contentType != null && (contentType.regionMatches(true, 0, "multipart/", 0, 10)
            || contentType.regionMatches(true, 0, MediaType.APPLICATION_FORM_URLENCODED_VALUE, 0,
                MediaType.APPLICATION_FORM_URLENCODED_VALUE.length()))) {
            chain.doFilter(request, response);
            return;
        }
        CacheRequestEnhanceWrapper cacheRequest;
        CacheResponseEnhanceWrapper cacheResponse;
        // 缓存 request, 解决二次读取问题
        if (request instanceof CacheRequestEnhanceWrapper) {
            cacheRequest = (CacheRequestEnhanceWrapper) request;
        } else {
            try {
                cacheRequest = new CacheRequestEnhanceWrapper(
                    new ContentCachingRequestWrapper(request, this.maxCachedBodySize), this.maxCachedBodySize);
            } catch (CacheRequestEnhanceWrapper.BodyTooLargeException e) {
                // 不使用 sendError，避免容器再次分发后把 413 改写为通用业务异常。
                response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write("{\"code\":413,\"message\":\"Request body exceeds cache limit\"}");
                return;
            }
        }
        // 缓存 response, 解决二次读取问题
        if (response instanceof CacheResponseEnhanceWrapper) {
            cacheResponse = (CacheResponseEnhanceWrapper) response;
        } else {
            cacheResponse = new CacheResponseEnhanceWrapper(new ContentCachingResponseWrapper(response));
        }
        chain.doFilter(cacheRequest, cacheResponse);
        // 在 filter 执行完成后, 将 response 拷贝回去, 避免二次读取时没有数据
        cacheResponse.copyBodyToResponse();
    }

}
