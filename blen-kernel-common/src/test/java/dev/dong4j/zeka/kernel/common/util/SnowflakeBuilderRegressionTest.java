package dev.dong4j.zeka.kernel.common.util;

import cn.hutool.core.lang.Snowflake;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 雪花 ID 回归测试，覆盖生成器复用及节点、时钟约束。 */
class SnowflakeBuilderRegressionTest {
    /** 连续和并发请求共享序列状态，不能每次从零开始。 */
    @Test
    void sequentialAndConcurrentCallsRemainUnique() {
        Set<Long> ids = ConcurrentHashMap.newKeySet();
        IntStream.range(0, 10000).forEach(i -> assertTrue(ids.add(SnowflakeBuilder.builder(1, 1))));
        IntStream.range(0, 100000).parallel().forEach(i -> assertTrue(ids.add(SnowflakeBuilder.builder(1, 1))));
        assertEquals(110000, ids.size());
    }

    /** 默认 API 与同节点显式 API 必须共用同一个生成器。 */
    @Test
    void defaultAndExplicitNodeShareSequence() {
        String previousWorker = System.getProperty("zeka-stack.snowflake.worker-id");
        String previousRegion = System.getProperty("zeka-stack.snowflake.data-center-id");
        System.setProperty("zeka-stack.snowflake.worker-id", "2");
        System.setProperty("zeka-stack.snowflake.data-center-id", "3");
        try {
            Set<Long> ids = ConcurrentHashMap.newKeySet();
            IntStream.range(0, 10000).forEach(i -> {
                assertTrue(ids.add(SnowflakeBuilder.builder()));
                assertTrue(ids.add(SnowflakeBuilder.builder(2, 3)));
            });
        } finally {
            restoreProperty("zeka-stack.snowflake.worker-id", previousWorker);
            restoreProperty("zeka-stack.snowflake.data-center-id", previousRegion);
        }
    }

    /** 恢复测试前的系统属性，不污染同一 JVM 中的其他测试。 */
    private void restoreProperty(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, value);
        }
    }

    /** 越界参数不能污染有限的生成器缓存。 */
    @Test
    void invalidNodeFails() {
        assertThrows(IllegalArgumentException.class, () -> SnowflakeBuilder.builder(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> SnowflakeBuilder.builder(0, 32));
    }

    /** 模拟大幅时钟回拨，验证不会通过重建实例绕开 Hutool 的拒绝策略。 */
    @Test
    @SuppressWarnings("unchecked")
    void clockRollbackFailsWithoutResettingGenerator() throws Exception {
        SnowflakeBuilder.builder(31, 31);
        Field generators = SnowflakeBuilder.class.getDeclaredField("GENERATORS");
        generators.setAccessible(true);
        Snowflake generator = ((Map<Long, Snowflake>) generators.get(null)).get(1023L);
        Field timestamp = Snowflake.class.getDeclaredField("lastTimestamp");
        timestamp.setAccessible(true);
        long previous = timestamp.getLong(generator);
        try {
            timestamp.setLong(generator, System.currentTimeMillis() + 60000);
            assertThrows(IllegalStateException.class, () -> SnowflakeBuilder.builder(31, 31));
        } finally {
            timestamp.setLong(generator, previous);
        }
    }
}
