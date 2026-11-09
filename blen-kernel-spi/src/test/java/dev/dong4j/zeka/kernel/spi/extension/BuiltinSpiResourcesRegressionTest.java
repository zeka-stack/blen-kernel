package dev.dong4j.zeka.kernel.spi.extension;

import dev.dong4j.zeka.kernel.spi.compiler.Compiler;
import dev.dong4j.zeka.kernel.spi.compiler.support.AdaptiveCompiler;
import dev.dong4j.zeka.kernel.spi.extension.factory.SpringExtensionFactory;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.GenericApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 内置 SPI 回归：从公开加载接口验证发布资源与当前接口和实现类包名一致。 */
public class BuiltinSpiResourcesRegressionTest {
    /** 内置工厂必须可发现，不能因旧资源文件名而悄悄得到空扩展集合。 */
    @Test
    void builtInFactoriesAreDiscoverable() {
        assertEquals(Set.of("spi", "spring"), SPILoader.getExtensionLoader(ExtensionFactory.class).getSupportedExtensions());
    }

    /** 发现编译器的名字只是前提，业务必须能通过同一公开 SPI 入口真正编译并调用类。 */
    @ParameterizedTest
    @ValueSource(strings = {"jdk", "javassist"})
    void namedCompilerCanCompileAndExecuteMinimalSource(String name) throws Exception {
        Compiler compiler = SPILoader.getExtensionLoader(Compiler.class).getExtension(name);
        String simpleName = "Compiled" + UUID.randomUUID().toString().replace("-", "");
        Class<?> compiled = compiler.compile("package spi.generated;\npublic class " + simpleName
            + " {\npublic static String value() { return \"compiled\"; }\n}", getClass().getClassLoader());
        assertEquals("compiled", compiled.getMethod("value").invoke(null));
    }

    /** 修正内置资源不能挤掉业务在公开 META-INF/spi 目录注册的扩展或默认别名。 */
    @Test
    void businessExtensionResourceAndDefaultAliasRemainUsable() {
        SPILoader<BusinessExtension> loader = SPILoader.getExtensionLoader(BusinessExtension.class);
        assertEquals("business", loader.getExtension("business").value());
        assertSame(loader.getExtension("business"), loader.getDefaultExtension());
        assertEquals(Set.of("business"), loader.getSupportedExtensions());
    }

    /** 请求不存在的扩展应明确失败，不能把空发现集合当作加载成功。 */
    @Test
    void missingBusinessExtensionFailsClearly() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
            () -> SPILoader.getExtensionLoader(BusinessExtension.class).getExtension("missing"));
        assertTrue(failure.getMessage().contains("missing"));
    }

    /** 自适应工厂应继续从业务上下文获取服务，并在测试结束后移除自身上下文。 */
    @Test
    void adaptiveFactoryFindsBusinessSpringBean() {
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            BusinessBean bean = new BusinessBean();
            context.registerBean("businessBean", BusinessBean.class, () -> bean);
            context.refresh();
            SpringExtensionFactory.addApplicationContext(context);
            try {
                ExtensionFactory factory = SPILoader.getExtensionLoader(ExtensionFactory.class).getAdaptiveExtension();
                assertSame(bean, factory.getExtension(BusinessBean.class, "businessBean"));
            } finally {
                SpringExtensionFactory.removeApplicationContext(context);
            }
        }
    }

    /** SPI 工厂分支应提供内置自适应编译器，不需要业务额外手工注册工厂。 */
    @Test
    void adaptiveFactoryProvidesCompilerExtension() {
        ExtensionFactory factory = SPILoader.getExtensionLoader(ExtensionFactory.class).getAdaptiveExtension();
        assertSame(SPILoader.getExtensionLoader(Compiler.class).getAdaptiveExtension(),
            factory.getExtension(Compiler.class, "compiler"));
    }

    /** 默认选择和显式选择均通过自适应入口执行，测试后恢复全局选择状态。 */
    @ParameterizedTest
    @ValueSource(strings = {"", "jdk"})
    void adaptiveCompilerSupportsDefaultAndExplicitChoice(String name) throws Exception {
        AdaptiveCompiler.setDefaultCompiler(name.isEmpty() ? null : name);
        try {
            String simpleName = "Adaptive" + UUID.randomUUID().toString().replace("-", "");
            Compiler compiler = SPILoader.getExtensionLoader(Compiler.class).getAdaptiveExtension();
            Class<?> compiled = compiler.compile("package spi.generated;\npublic class " + simpleName
                + " {\npublic static String value() { return \"adaptive\"; }\n}", getClass().getClassLoader());
            assertEquals("adaptive", compiled.getMethod("value").invoke(null));
        } finally {
            AdaptiveCompiler.setDefaultCompiler(null);
        }
    }

    /** 业务扩展的接口和别名不依赖框架包名。 */
    @SPI("business")
    public interface BusinessExtension {
        /** 返回业务结果以确认扩展被实际调用。 */
        String value();
    }

    /** 模拟由业务独立发布的公开 SPI 实现。 */
    public static class BusinessProvider implements BusinessExtension {
        /** 无状态业务实现，只验证资源入口与执行结果。 */
        @Override
        public String value() {
            return "business";
        }
    }

    /** 普通业务 Bean 用于确认 Spring 工厂兼容，无需实现 SPI 接口。 */
    public static class BusinessBean {
    }
}
