package dev.dong4j.zeka.kernel.common.util;

import cn.hutool.core.lang.Snowflake;
import java.net.Inet4Address;
import java.net.UnknownHostException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.LongSupplier;
import lombok.experimental.UtilityClass;
import org.apache.commons.lang3.StringUtils;

/**
 * <p>Description: 雪花算法生成全局唯一 id </p>
 * <p>同一进程按节点复用生成器；跨进程的节点编号由部署方保证唯一。
 * 默认节点可通过系统属性 zeka-stack.snowflake.worker-id/data-center-id 显式指定。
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
        private static final long WORKER_ID = configuredId("worker-id", SnowflakeBuilder::getWorkId);
        /** 默认区域节点。 */
        private static final long DATA_CENTER_ID = configuredId("data-center-id", SnowflakeBuilder::getDataCenterId);
    }

    /**
     * 解析显式节点编号；非法值直接失败，避免静默切换到另一个节点。
     *
     * @param name 属性后缀
     * @param fallback 未配置时的节点来源
     * @return 节点编号
     */
    private static long configuredId(String name, LongSupplier fallback) {
        String value = System.getProperty("zeka-stack.snowflake." + name);
        return value == null ? fallback.getAsLong() : Long.parseLong(value);
    }

    /**
     * 活动机器编号
     *
     * @return work id
     * @since 1.0.0
     */
    private static Long getWorkId() {
        try {
            String hostAddress = Inet4Address.getLocalHost().getHostAddress();
            int[] ints = StringUtils.toCodePoints(hostAddress);
            int sums = 0;
            for (int b : ints) {
                sums += b;
            }
            return (long) (sums % 32);
        } catch (UnknownHostException e) {
            throw new IllegalStateException("Cannot determine Snowflake worker-id; configure an explicit node", e);
        }
    }

    /**
     * 区域编号
     *
     * @return data center id
     * @since 1.0.0
     */
    private static Long getDataCenterId() {
        String hostName = SystemUtils.getHostName();
        if (StringUtils.isBlank(hostName)) {
            hostName = NetUtils.getLocalHost();
        }
        int[] ints = StringUtils.toCodePoints(hostName);
        int sums = 0;
        for (int i : ints) {
            sums += i;
        }
        return (long) (sums % 32);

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
