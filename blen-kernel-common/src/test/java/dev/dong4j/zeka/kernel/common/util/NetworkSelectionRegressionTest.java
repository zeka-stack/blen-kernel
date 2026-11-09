package dev.dong4j.zeka.kernel.common.util;

import dev.dong4j.zeka.kernel.common.start.LauncherInitiation;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.StandardEnvironment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** 网络选址回归：通过公开 NetUtils API 验证 OS 网卡边界和 Launcher 属性覆盖。 */
class NetworkSelectionRegressionTest {
    /** 每次首次选址在独立 JVM 运行，避免依赖私有缓存复位或污染当前测试进程的系统属性。 */
    @TempDir
    Path directory;

    /** 正常地址、显式规则和失败诊断都从公开选址结果验收，不依赖开发者机器的网卡。 */
    @ParameterizedTest
    @CsvSource({"ten-default,10.20.30.40", "172-default,172.20.30.40", "192-default,192.168.30.40",
        "preferred,192.168.30.40", "preferred-regex,192.168.30.40", "preferred-list,10.20.30.40",
        "ignored,192.168.30.40", "docker-default,192.168.30.40", "ignored-off,172.20.30.40",
        "unmatched,failed", "all-ignored,failed", "loopback-only,failed", "down-only,failed", "explicit-bind,10.99.88.77"})
    void selectsConfiguredAddressOrFailsClearly(String scenario, String expected) throws Exception {
        Path output = directory.resolve(scenario + ".log");
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-cp", System.getProperty("java.class.path"), NetworkProbe.class.getName(), scenario)
            .redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try {
            assertTrue(process.waitFor(25, TimeUnit.SECONDS), "network probe completed");
            String log = Files.readString(output, StandardCharsets.UTF_8);
            assertEquals(0, process.exitValue(), log);
            assertTrue(log.contains("network-result=" + expected), log);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    /** Launcher 不应在每个组件的默认属性里注入作者内网的网段偏好。 */
    @Test
    void launcherDefaultsDoNotPreferAnAuthorNetwork() {
        Properties defaults = defaults(new StandardEnvironment(), Map.of());
        assertFalse(defaults.containsKey("spring.cloud.inetutils.preferred-networks"));
        assertTrue("veth0".matches(defaults.getProperty("spring.cloud.inetutils.ignored-interfaces[0]")));
        assertTrue("vnet12".matches(defaults.getProperty("spring.cloud.inetutils.ignored-interfaces[1]")));
        assertTrue("docker0".matches(defaults.getProperty("spring.cloud.inetutils.ignored-interfaces[2]")));
    }

    /** 业务 Spring 配置仍优先于 Launcher 的低优先级默认源。 */
    @ParameterizedTest
    @ValueSource(strings = {"10.", "172.", "192.168."})
    void explicitSpringNetworkRulesRemainAuthoritative(String preferred) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("business", Map.of(
            "spring.cloud.inetutils.preferred-networks", preferred,
            "spring.cloud.inetutils.ignored-interfaces[0]", "business.*")));
        environment.getPropertySources().addLast(new PropertiesPropertySource("launcher-defaults",
            defaults(environment, Map.of())));
        assertEquals(preferred, environment.getProperty("spring.cloud.inetutils.preferred-networks"));
        assertEquals("business.*", environment.getProperty("spring.cloud.inetutils.ignored-interfaces[0]"));
    }

    /** 自定义启动 SPI 提供的规则也不应被框架的通用默认值替换。 */
    @Test
    void businessLauncherDefaultsRemainIntact() {
        Properties values = defaults(new StandardEnvironment(), Map.of(
            "spring.cloud.inetutils.preferred-networks", "172.", "spring.cloud.inetutils.ignored-interfaces[0]", "custom.*"));
        assertEquals("172.", values.getProperty("spring.cloud.inetutils.preferred-networks"));
        assertEquals("custom.*", values.getProperty("spring.cloud.inetutils.ignored-interfaces[0]"));
    }

    /** 调用真实的启动 SPI 包装入口，使用可修改的业务默认 Map。 */
    private static Properties defaults(StandardEnvironment environment, Map<String, Object> business) {
        LauncherInitiation initiation = new LauncherInitiation() {
            @Override
            public Map<String, Object> setDefaultProperties(org.springframework.core.env.ConfigurableEnvironment env,
                                                            String appName, boolean local) {
                return new HashMap<>(business);
            }

            @Override
            public String getName() {
                return "network-regression";
            }
        };
        Properties defaults = new Properties();
        initiation.launcherWrapper(environment, defaults, "network-regression", false);
        return defaults;
    }

    /** 仅替换 OS 的网卡枚举和主机回退，真实执行框架的配置解析及全部选址逻辑。 */
    public static class NetworkProbe {
        /** 子进程通过启动前属性覆盖模拟部署差异，JVM 退出后自动释放缓存和 Mockito。 */
        public static void main(String[] args) throws Exception {
            String scenario = args[0];
            Inet4Address loopback = address("127.0.0.1", false);
            List<NetworkInterface> interfaces;
            switch (scenario) {
                case "ten-default" -> interfaces = List.of(network("lan0", "10.20.30.40", false, true));
                case "172-default" -> interfaces = List.of(network("lan0", "172.20.30.40", false, true));
                case "192-default" -> interfaces = List.of(network("lan0", "192.168.30.40", false, true));
                case "preferred" -> {
                    System.setProperty("preferredNetworks", "192.168");
                    interfaces = List.of(network("lan0", "10.20.30.40", true, true),
                        network("lan1", "192.168.30.40", true, true));
                }
                case "preferred-regex", "preferred-list" -> {
                    System.setProperty("preferredNetworks", "preferred-regex".equals(scenario) ? "192\\.168\\..*" : "10.,192.168.");
                    interfaces = List.of(network("lan0", "10.20.30.40", true, true),
                        network("lan1", "192.168.30.40", true, true));
                }
                case "ignored" -> {
                    System.setProperty("ignoredInterfaces", "blocked.*");
                    interfaces = List.of(network("blocked0", "10.20.30.40", true, true),
                        network("lan1", "192.168.30.40", true, true));
                }
                case "docker-default" -> interfaces = List.of(network("docker0", "172.20.30.40", true, true),
                    network("lan1", "192.168.30.40", true, true));
                case "ignored-off" -> {
                    System.setProperty("ignoredInterfaces", "");
                    interfaces = List.of(network("docker0", "172.20.30.40", true, true));
                }
                case "unmatched" -> {
                    System.setProperty("preferredNetworks", "192.168");
                    interfaces = List.of(network("lan0", "10.20.30.40", true, true));
                }
                case "all-ignored" -> {
                    System.setProperty("ignoredInterfaces", ".*");
                    interfaces = List.of(network("lan0", "192.168.30.40", true, true));
                }
                case "loopback-only" -> interfaces = List.of(network("lo0", "127.0.0.1", true, true));
                case "down-only" -> interfaces = List.of(network("lan0", "192.168.30.40", true, false));
                case "explicit-bind" -> {
                    System.setProperty("ZEKA_IP_TO_BIND", "10.99.88.77");
                    interfaces = List.of();
                }
                default -> throw new IllegalArgumentException(scenario);
            }
            try (MockedStatic<NetworkInterface> networks = mockStatic(NetworkInterface.class);
                 MockedStatic<InetAddress> addresses = mockStatic(InetAddress.class)) {
                networks.when(NetworkInterface::getNetworkInterfaces).thenAnswer(call -> Collections.enumeration(interfaces));
                addresses.when(InetAddress::getLocalHost).thenReturn(loopback);
                if ("explicit-bind".equals(scenario)) {
                    System.out.println("network-result=" + NetUtils.getIpByConfig());
                    return;
                }
                try {
                    InetAddress selected = NetUtils.getLocalAddress();
                    assertEquals(selected, NetUtils.getLocalAddress(), "successful address remains cached");
                    System.out.println("network-result=" + selected.getHostAddress());
                } catch (IllegalStateException failure) {
                    assertTrue(failure.getMessage().contains("preferredNetworks"), failure.getMessage());
                    assertTrue(failure.getMessage().contains("ignoredInterfaces"), failure.getMessage());
                    System.out.println("network-result=failed");
                }
            }
        }

        /** 模拟可枚举的 OS 网卡；所有地址均为人工数据，不执行真实网络探测。 */
        private static NetworkInterface network(String name, String ip, boolean reachable, boolean up) throws Exception {
            NetworkInterface network = mock(NetworkInterface.class);
            Inet4Address address = address(ip, reachable);
            when(network.getName()).thenReturn(name);
            when(network.getDisplayName()).thenReturn(name);
            when(network.getIndex()).thenReturn("lan1".equals(name) ? 2 : 1);
            when(network.isUp()).thenReturn(up);
            when(network.isLoopback()).thenReturn(ip.startsWith("127."));
            when(network.getInetAddresses()).thenAnswer(call -> Collections.enumeration(List.of(address)));
            return network;
        }

        /** InetAddress 也是 OS 边界，连通性结果由场景控制以覆盖首选和回退两条路径。 */
        private static Inet4Address address(String ip, boolean reachable) throws Exception {
            Inet4Address address = mock(Inet4Address.class);
            when(address.getHostAddress()).thenReturn(ip);
            when(address.isLoopbackAddress()).thenReturn(ip.startsWith("127."));
            when(address.isSiteLocalAddress()).thenReturn(!ip.startsWith("127."));
            when(address.isReachable(100)).thenReturn(reachable);
            return address;
        }
    }
}
