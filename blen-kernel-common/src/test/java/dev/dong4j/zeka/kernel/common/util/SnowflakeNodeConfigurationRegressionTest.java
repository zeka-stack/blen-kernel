package dev.dong4j.zeka.kernel.common.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 独立 JVM 验证默认节点配置，避免静态初始化缓存掩盖缺配置或重启行为。 */
@Timeout(60)
class SnowflakeNodeConfigurationRegressionTest {
    @TempDir
    Path directory;

    /** 缺失任一配置、空白、非法数字与越界值均不得回退到本机地址。 */
    @Test
    void defaultApiRequiresTwoValidNodeProperties() throws Exception {
        String[][] invalid = {{null, null}, {"1", null}, {null, "2"}, {"", "2"},
            {" ", "2"}, {"bad", "2"}, {"-1", "2"}, {"32", "2"}, {"1", "32"}};
        for (String[] pair : invalid) {
            RunningProbe probe = start(pair[0], pair[1], false);
            String output = finish(probe);
            assertNotEquals(0, probe.process.exitValue(),
                "Invalid node configuration must fail: " + output.substring(0, Math.min(output.length(), 2000)));
            String property = pair[0] != null && pair[0].equals("1") ? "data-center-id" : "worker-id";
            assertTrue(output.contains("zeka-stack.snowflake." + property), output);
            assertFalse(output.contains("ID|"), "No ID may be emitted before validation");
        }
    }

    /** 显式 API 不依赖默认配置，仍支持由使用方传入节点号。 */
    @Test
    void explicitApiWorksWithoutDefaultProperties() throws Exception {
        RunningProbe probe = start(null, null, true);
        Set<Long> ids = ids(finish(probe));
        assertEquals(0, probe.process.exitValue());
        assertEquals(10000, ids.size());
        assertNode(ids, 7, 8);
    }

    /** 两个独立进程使用不同节点，验证真实跨 JVM 的 ID 空间隔离。 */
    @Test
    void differentConfiguredNodesRemainUniqueAcrossProcesses() throws Exception {
        RunningProbe first = start("4", "5", false);
        RunningProbe second = start("6", "5", false);
        Set<Long> firstIds = ids(finish(first));
        Set<Long> secondIds = ids(finish(second));
        assertEquals(0, first.process.exitValue());
        assertEquals(0, second.process.exitValue());
        assertEquals(10000, firstIds.size());
        assertEquals(10000, secondIds.size());
        assertNode(firstIds, 4, 5);
        assertNode(secondIds, 6, 5);
        firstIds.addAll(secondIds);
        assertEquals(20000, firstIds.size());
    }

    /** 正常重启沿用显式节点；本测试不声称覆盖跨重启时钟回拨。 */
    @Test
    void normalRestartRetainsConfiguredNode() throws Exception {
        RunningProbe first = start("9", "10", false);
        Set<Long> firstIds = ids(finish(first));
        RunningProbe restarted = start("9", "10", false);
        Set<Long> restartedIds = ids(finish(restarted));
        assertEquals(0, first.process.exitValue());
        assertEquals(0, restarted.process.exitValue());
        assertEquals(10000, firstIds.size());
        assertEquals(10000, restartedIds.size());
        assertNode(firstIds, 9, 10);
        assertNode(restartedIds, 9, 10);
        firstIds.addAll(restartedIds);
        assertEquals(20000, firstIds.size());
    }

    /** 使用当前测试 JDK 和 classpath，输出写文件以免子进程被管道缓冲区阻塞。 */
    private RunningProbe start(String worker, String region, boolean explicit) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        if (worker != null) {
            command.add("-Dzeka-stack.snowflake.worker-id=" + worker);
        }
        if (region != null) {
            command.add("-Dzeka-stack.snowflake.data-center-id=" + region);
        }
        command.add("-cp");
        command.add(System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")));
        command.add(Probe.class.getName());
        command.add(Boolean.toString(explicit));
        Path output = Files.createTempFile(directory, "snowflake-", ".log");
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.toFile());
        // 防止外部 Java 启动参数偷偷补齐缺失配置，破坏隔离用例。
        builder.environment().remove("JAVA_TOOL_OPTIONS");
        builder.environment().remove("JDK_JAVA_OPTIONS");
        builder.environment().remove("_JAVA_OPTIONS");
        return new RunningProbe(builder.start(), output);
    }

    /** 有界等待并回收超时子进程，避免测试留下生成器进程。 */
    private String finish(RunningProbe probe) throws Exception {
        try {
            assertTrue(probe.process.waitFor(20, TimeUnit.SECONDS), "Snowflake probe timed out");
            return Files.readString(probe.output);
        } finally {
            if (probe.process.isAlive()) {
                probe.process.destroyForcibly();
            }
        }
    }

    /** 只解析探针 ID 行，保留其他 JVM 输出供失败诊断。 */
    private Set<Long> ids(String output) {
        Set<Long> ids = new HashSet<>();
        output.lines().filter(line -> line.startsWith("ID|"))
            .forEach(line -> assertTrue(ids.add(Long.parseLong(line.substring(3))), "Duplicate ID"));
        return ids;
    }

    /** 验证实际 ID 编码的节点字段，而非仅检查系统属性字符串。 */
    private void assertNode(Set<Long> ids, long worker, long region) {
        ids.forEach(id -> {
            assertEquals(worker, (id >>> 12) & 31);
            assertEquals(region, (id >>> 17) & 31);
        });
    }

    /** 保存进程及其输出路径，便于两个 JVM 同时运行。 */
    private record RunningProbe(Process process, Path output) { }

    /** 子进程入口单独初始化生产生成器，不复用父测试 JVM 的静态状态。 */
    public static class Probe {
        /** 生成固定数量的 ID，默认与显式 API 分别验证。 */
        public static void main(String[] args) {
            boolean explicit = Boolean.parseBoolean(args[0]);
            for (int i = 0; i < 10000; i++) {
                System.out.println("ID|" + (explicit ? SnowflakeBuilder.builder(7, 8) : SnowflakeBuilder.builder()));
            }
        }
    }
}
