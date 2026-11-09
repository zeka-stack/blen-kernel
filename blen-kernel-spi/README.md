---
published: 2022.06.27
---

# SPI 机制

## 概述

`blen-kernel-spi` 是 Zeka.Stack 框架的 SPI (Service Provider Interface) 模块，提供了服务提供者接口的实现，支持动态服务发现和加载。该模块基于
Java SPI 机制，提供了更强大的服务扩展能力。

## 主要功能

### 1. SPI 工具类

- **SpiStringUtils**: SPI 字符串工具类
- 支持 SPI 相关的字符串处理
- 提供便捷的工具方法

### 2. 并发支持

- **ConcurrentHashSet**: 并发哈希集合
- 支持线程安全的集合操作
- 提供高性能的并发数据结构

### 3. URL 处理

- **URL**: URL 工具类
- 支持 URL 解析和构建
- 提供 URL 相关的工具方法

### 4. 编译器支持

- **AbstractCompiler**: 抽象编译器
- **JdkCompiler**: JDK 编译器实现
- 支持动态代码编译
- 支持运行时代码生成

## 核心特性

### 1. 服务发现

- 基于 Java SPI 机制
- 支持动态服务加载
- 支持服务优先级管理

### 2. 动态编译

- 支持运行时代码编译
- 支持多种编译器实现
- 支持类加载器管理

### 3. 并发安全

- 线程安全的数据结构
- 支持高并发场景
- 提供性能优化

## 依赖关系

### 核心依赖

- **blen-kernel-common**: 基础功能依赖
- **spring-context**: Spring 上下文支持
- **jakarta.servlet:jakarta.servlet-api**: Servlet API

## 使用方式

### 1. 添加依赖

```xml
<dependency>
    <groupId>dev.dong4j</groupId>
    <artifactId>blen-kernel-spi</artifactId>
    <version>${blen-kernel.version}</version>
</dependency>
```

### 2. 服务提供者实现

```java
public class CustomServiceProvider implements ServiceProvider {

    @Override
    public String getServiceName() {
        return "custom-service";
    }

    @Override
    public Object getService() {
        return new CustomServiceImpl();
    }
}
```

### 3. 服务发现

```java
@Service
public class ServiceDiscovery {

    public <T> T getService(Class<T> serviceClass) {
        ServiceLoader<T> serviceLoader = ServiceLoader.load(serviceClass);
        return serviceLoader.findFirst().orElse(null);
    }
}
```

### 4. 动态编译

```java
@Service
public class DynamicCompiler {

    private final Compiler compiler = SPILoader.getExtensionLoader(Compiler.class).getExtension("jdk");

    public Class<?> compile(String sourceCode) {
        return compiler.compile(sourceCode, getClass().getClassLoader());
    }
}
```

## 配置说明

### 内置资源与业务扩展

`SPILoader` 按接口全限定名读取资源，区别于 JDK `ServiceLoader` 的 `META-INF/services` 格式。内置资源位于 `META-INF/spi/internal/`：

- `dev.dong4j.zeka.kernel.spi.extension.ExtensionFactory`：`spi`、`spring` 与自适应工厂。
- `dev.dong4j.zeka.kernel.spi.compiler.Compiler`：`jdk`、`javassist` 与自适应编译器，默认选择 `javassist`。

业务继续在 `META-INF/spi/<业务接口全限定名>` 中按 `别名=实现类全限定名` 注册，实现类及接口无需放在框架包名下；接口标记 `@SPI`，可用 `@SPI("别名")` 指定默认值。现有 internal/spi/spiservices 读取入口及扩展别名保持不变。Spring Bean 扩展仍通过 SpringExtensionFactory 注册的业务上下文获取。

运行编译要求 JDK 17，JDK 编译器的 source/target 与之对齐；Javassist 使用公开子类加载器定义动态类，以框架选择的加载器为父加载器，无需开放 java.lang 模块。动态类应通过可公开访问的接口交互，不依赖与父加载器中类共享运行时包的包级访问。缺失的扩展名称会明确抛出异常。

## 版本历史

- **1.0.0**: 初始版本，基础 SPI 功能

## 贡献指南

欢迎提交 Issue 和 Pull Request 来改进这个模块。

## 许可证

MIT License
