package dev.dong4j.zeka.kernel.common.util;

import dev.dong4j.zeka.kernel.common.enums.ZekaEnv;
import dev.dong4j.zeka.kernel.common.exception.PropertiesException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.env.StandardEnvironment;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 环境识别回归：部署环境与功能 profile 分开判定，不修改 Spring 的激活列表。 */
class EnvironmentClassificationRegressionTest {

    /** production 别名和功能 profiles 不应让生产环境退化成 DEV。 */
    @ParameterizedTest
    @CsvSource({"prod,PROD", "'prod,mysql',PROD", "'mysql,production',PROD", "'dev,mysql',DEV", "local,LOCAL", "'test,redis',TEST"})
    void recognizesEnvironmentAmongFeatureProfiles(String profiles, String expected) {
        assertEquals(expected, ZekaEnv.of(profiles).name());
    }

    /** 未声明或未知部署环境不得获得开发环境的权限。 */
    @ParameterizedTest
    @ValueSource(strings = {"", "default", "mysql", "production-blue"})
    void unknownEnvironmentDoesNotBecomeDevelopment(String profiles) {
        assertNotEquals(ZekaEnv.DEV, ZekaEnv.of(profiles));
        assertNotEquals(ZekaEnv.LOCAL, ZekaEnv.of(profiles));
    }

    /** 同时激活多个不同部署环境时明确失败，而不是按顺序挑选一个。 */
    @ParameterizedTest
    @ValueSource(strings = {"prod,dev", "local,test", "production,prev"})
    void conflictingEnvironmentsAreRejected(String profiles) {
        assertThrows(PropertiesException.class, () -> ZekaEnv.of(profiles));
    }

    /** ConfigKit 的公开生产判定也必须读取 Spring 实际激活的完整列表。 */
    @ParameterizedTest
    @ValueSource(strings = {"prod", "prod,mysql", "mysql,production"})
    void configKitRecognizesProductionFromActiveProfiles(String profiles) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.setActiveProfiles(profiles.split(","));
        ConfigKit.init(environment);
        try {
            assertTrue(ConfigKit.isProd());
            assertEquals(profiles, ConfigKit.getProfile());
        } finally {
            ConfigKit.init(new StandardEnvironment());
        }
    }

    /** profiles 可用于加载多个配置文件，环境识别不能将它们写回成单个 JVM 属性。 */
    @Test
    void springProfilesAndJvmPropertyArePreserved() {
        String key = "spring.profiles.active";
        String previous = System.setProperty(key, ConfigKit.DEFAULT_PROFILE);
        StandardEnvironment environment = new StandardEnvironment();
        environment.setActiveProfiles("prod", "mysql");
        try {
            assertEquals("prod,mysql", ConfigKit.getProfile(environment));
            assertArrayEquals(new String[] {"prod", "mysql"}, environment.getActiveProfiles());
            assertEquals(ConfigKit.DEFAULT_PROFILE, System.getProperty(key));
        } finally {
            if (previous == null) {
                System.clearProperty(key);
            } else {
                System.setProperty(key, previous);
            }
        }
    }
}
