package dev.dong4j.zeka.kernel.common.util;

import cn.hutool.core.lang.Snowflake;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import lombok.experimental.UtilityClass;

/**
 * <p>Description: 雪花算法生成全局唯一 id </p>
 * <p>同一进程按节点复用生成器；跨进程的节点编号由部署方保证唯一。
 * 默认节点必须通过系统属性 zeka-stack.snowflake.worker-id/data-center-id 显式指定。
 * 缺配置时首次调用失败，不使用 IP 或主机名取模推导节点号。
 * 沿用 Hutool 的时钟回拨策略，超过容忍范围时拒绝生成，不重建实例重置序列。
 *
 * @author dong4j
 * @version 1.0.0
 * @email "mailto:dongshijie@gmail.com"
 * @date 2020.04.18 21:14
 * @since 1.0.0
 */
@UtilityClass
public class SnowflakeBuilder {
    /** 编号空间仅有 32 * 32 个节点，缓存不允许通过淘汰重置序列。 */
    private static final ConcurrentMap<Long, Snowflake> GENERATORS = new ConcurrentHashMap<>();

    /** 延迟初始化默认节点，显式节点 API 不依赖本机网络或默认配置。 */
    private static class DefaultNode {
        /** 默认工作节点。 */
        private static final long WORKER_ID = configuredId("worker-id");
        /** 默认区域节点。 */
        private static final long DATA_CENTER_ID = configuredId("data-center-id");
    }

    /**
     * 解析部署方分配的节点编号；首次初始化失败后不可通过改属性绕过初始化约束。
     *
     * @param name 属性后缀
     * @return 节点编号
     */
    private static long configuredId(String name) {
        String property = "zeka-stack.snowflake." + name;
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Snowflake requires explicit node property '" + property + "'");
        }
        try {
            long id = Long.parseLong(value);
            if (id < 0 || id > 31) {
                throw new IllegalArgumentException("Snowflake node property '" + property + "' must be between 0 and 31");
            }
            return id;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Snowflake node property '" + property + "' must be an integer between 0 and 31", e);
        }
    }

    /**
     * Builder long
     *
     * @return the long
     * @since 1.0.0
     */
    public static long builder() {
        return builder(DefaultNode.WORKER_ID, DefaultNode.DATA_CENTER_ID);
    }

    /**
     * Builder long
     *
     * @param workerId worker id
     * @param regionId region id
     * @return the long
     * @since 1.0.0
     */
    public static long builder(long workerId, long regionId) {
        if (workerId < 0 || workerId > 31 || regionId < 0 || regionId > 31) {
            throw new IllegalArgumentException("Snowflake workerId and regionId must be between 0 and 31");
        }
        long node = (regionId << 5) | workerId;
        return GENERATORS.computeIfAbsent(node, ignored -> new Snowflake(workerId, regionId)).nextId();
    }
}
