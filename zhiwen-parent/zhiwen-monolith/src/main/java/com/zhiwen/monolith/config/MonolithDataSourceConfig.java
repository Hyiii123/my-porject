package com.zhiwen.monolith.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.github.pagehelper.PageInterceptor;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.util.Properties;
import javax.sql.DataSource;
import org.apache.ibatis.logging.nologging.NoLoggingImpl;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

/**
 * 2C2G 单体五逻辑库多数据源配置。
 *
 * <p>严格沿用微服务版 5 个逻辑库（zhiwen_system / zhiwen_education / zhiwen_trade / zhiwen_customer / zhiwen_file），
 * 零 SQL 改造且支持从微服务 MySQL 直接 mysqldump 无缝迁移；每个池配置 minIdle=1、maxPool=4..8，
 * 常驻空闲连接仅 5 条，极大压缩 MySQL 服务端线程与连接缓冲内存占用。</p>
 */
@Configuration
public class MonolithDataSourceConfig {

    @Value("${zhiwen.monolith.mysql.host:127.0.0.1}")
    private String mysqlHost;

    @Value("${zhiwen.monolith.mysql.port:3306}")
    private int mysqlPort;

    @Value("${zhiwen.monolith.mysql.username:root}")
    private String mysqlUsername;

    @Value("${zhiwen.monolith.mysql.password:ZwLocalRoot@2026}")
    private String mysqlPassword;

    @Value("${zhiwen.monolith.mysql.params:useUnicode=true&characterEncoding=utf8&zeroDateTimeBehavior=convertToNull&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&rewriteBatchedStatements=true}")
    private String mysqlParams;

    @Value("${zhiwen.monolith.mysql.schema.system:zhiwen_system}")
    private String systemSchema;

    @Value("${zhiwen.monolith.mysql.schema.education:zhiwen_education}")
    private String educationSchema;

    @Value("${zhiwen.monolith.mysql.schema.trade:zhiwen_trade}")
    private String tradeSchema;

    @Value("${zhiwen.monolith.mysql.schema.customer:zhiwen_customer}")
    private String customerSchema;

    @Value("${zhiwen.monolith.mysql.schema.file:zhiwen_file}")
    private String fileSchema;

    private HikariDataSource buildPool(String poolName, String schema, int maxPoolSize) {
        HikariConfig cfg = new HikariConfig();
        cfg.setPoolName("hk-" + poolName);
        cfg.setDriverClassName("com.mysql.cj.jdbc.Driver");
        cfg.setJdbcUrl(String.format("jdbc:mysql://%s:%d/%s?%s", mysqlHost, mysqlPort, schema, mysqlParams));
        cfg.setUsername(mysqlUsername);
        cfg.setPassword(mysqlPassword);
        cfg.setMinimumIdle(1);
        cfg.setMaximumPoolSize(maxPoolSize);
        cfg.setIdleTimeout(180_000L);
        cfg.setMaxLifetime(600_000L);
        cfg.setConnectionTimeout(10_000L);
        cfg.setValidationTimeout(2_000L);
        return new HikariDataSource(cfg);
    }

    private MybatisPlusInterceptor buildMybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }

    private PageInterceptor buildPageHelperInterceptor() {
        PageInterceptor pageInterceptor = new PageInterceptor();
        Properties props = new Properties();
        props.setProperty("helperDialect", "mysql");
        props.setProperty("reasonable", "true");
        props.setProperty("supportMethodsArguments", "true");
        pageInterceptor.setProperties(props);
        return pageInterceptor;
    }

    private SqlSessionFactory buildSqlSessionFactory(
            DataSource dataSource,
            String mapperLocationPattern,
            String typeAliasesPackage,
            IdType idType,
            boolean withPageHelper) throws Exception {

        MybatisSqlSessionFactoryBean factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(dataSource);
        if (mapperLocationPattern != null && !mapperLocationPattern.isBlank()) {
            factory.setMapperLocations(new PathMatchingResourcePatternResolver().getResources(mapperLocationPattern));
        }
        factory.setTypeAliasesPackage(typeAliasesPackage);

        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setCallSettersOnNulls(true);
        configuration.setLogImpl(NoLoggingImpl.class);
        factory.setConfiguration(configuration);

        GlobalConfig globalConfig = new GlobalConfig();
        globalConfig.setBanner(false);
        GlobalConfig.DbConfig dbConfig = new GlobalConfig.DbConfig();
        dbConfig.setIdType(idType);
        dbConfig.setLogicDeleteField("delFlag");
        dbConfig.setLogicDeleteValue("1");
        dbConfig.setLogicNotDeleteValue("0");
        globalConfig.setDbConfig(dbConfig);
        factory.setGlobalConfig(globalConfig);

        if (withPageHelper) {
            factory.setPlugins(new Interceptor[]{buildMybatisPlusInterceptor(), buildPageHelperInterceptor()});
        } else {
            factory.setPlugins(new Interceptor[]{buildMybatisPlusInterceptor()});
        }
        return factory.getObject();
    }

    // ==================== 1. System (zhiwen_system) ====================

    @Primary
    @Bean("systemDataSource")
    public DataSource systemDataSource() {
        return buildPool("system", systemSchema, 6);
    }

    @Primary
    @Bean("systemSqlSessionFactory")
    public SqlSessionFactory systemSqlSessionFactory(@Qualifier("systemDataSource") DataSource ds) throws Exception {
        return buildSqlSessionFactory(
                ds,
                "classpath*:mapper/system/*Mapper.xml",
                "com.zhiwen.system.domain,com.zhiwen.system.api.domain",
                IdType.AUTO,
                true);
    }

    @Primary
    @Bean("systemTransactionManager")
    public DataSourceTransactionManager systemTransactionManager(@Qualifier("systemDataSource") DataSource ds) {
        return new DataSourceTransactionManager(ds);
    }

    @Primary
    @Bean("systemJdbcTemplate")
    public JdbcTemplate systemJdbcTemplate(@Qualifier("systemDataSource") DataSource ds) {
        return new JdbcTemplate(ds);
    }

    // ==================== 2. Education (zhiwen_education) ====================

    @Bean("educationDataSource")
    public DataSource educationDataSource() {
        return buildPool("education", educationSchema, 8);
    }

    @Bean("educationSqlSessionFactory")
    public SqlSessionFactory educationSqlSessionFactory(@Qualifier("educationDataSource") DataSource ds) throws Exception {
        return buildSqlSessionFactory(ds, null, "com.zhiwen.education.domain", IdType.INPUT, false);
    }

    @Bean("educationTransactionManager")
    public DataSourceTransactionManager educationTransactionManager(@Qualifier("educationDataSource") DataSource ds) {
        return new DataSourceTransactionManager(ds);
    }

    @Bean("educationJdbcTemplate")
    public JdbcTemplate educationJdbcTemplate(@Qualifier("educationDataSource") DataSource ds) {
        return new JdbcTemplate(ds);
    }

    // ==================== 3. Trade (zhiwen_trade) ====================

    @Bean("tradeDataSource")
    public DataSource tradeDataSource() {
        return buildPool("trade", tradeSchema, 6);
    }

    @Bean("tradeSqlSessionFactory")
    public SqlSessionFactory tradeSqlSessionFactory(@Qualifier("tradeDataSource") DataSource ds) throws Exception {
        return buildSqlSessionFactory(ds, null, "com.zhiwen.trade.domain", IdType.INPUT, false);
    }

    @Bean("tradeTransactionManager")
    public DataSourceTransactionManager tradeTransactionManager(@Qualifier("tradeDataSource") DataSource ds) {
        return new DataSourceTransactionManager(ds);
    }

    @Bean("tradeJdbcTemplate")
    public JdbcTemplate tradeJdbcTemplate(@Qualifier("tradeDataSource") DataSource ds) {
        return new JdbcTemplate(ds);
    }

    // ==================== 4. Customer (zhiwen_customer) ====================

    @Bean("customerDataSource")
    public DataSource customerDataSource() {
        return buildPool("customer", customerSchema, 8);
    }

    @Bean("customerSqlSessionFactory")
    public SqlSessionFactory customerSqlSessionFactory(@Qualifier("customerDataSource") DataSource ds) throws Exception {
        return buildSqlSessionFactory(ds, null, "com.zhiwen.customer.domain", IdType.INPUT, false);
    }

    @Bean("customerTransactionManager")
    public DataSourceTransactionManager customerTransactionManager(@Qualifier("customerDataSource") DataSource ds) {
        return new DataSourceTransactionManager(ds);
    }

    @Bean("customerJdbcTemplate")
    public JdbcTemplate customerJdbcTemplate(@Qualifier("customerDataSource") DataSource ds) {
        return new JdbcTemplate(ds);
    }

    // ==================== 5. File (zhiwen_file) ====================

    @Bean("fileDataSource")
    public DataSource fileDataSource() {
        return buildPool("file", fileSchema, 4);
    }

    @Bean("fileSqlSessionFactory")
    public SqlSessionFactory fileSqlSessionFactory(@Qualifier("fileDataSource") DataSource ds) throws Exception {
        return buildSqlSessionFactory(ds, null, "com.zhiwen.file.domain", IdType.INPUT, false);
    }

    @Bean("fileTransactionManager")
    public DataSourceTransactionManager fileTransactionManager(@Qualifier("fileDataSource") DataSource ds) {
        return new DataSourceTransactionManager(ds);
    }

    @Bean("fileJdbcTemplate")
    public JdbcTemplate fileJdbcTemplate(@Qualifier("fileDataSource") DataSource ds) {
        return new JdbcTemplate(ds);
    }

    // ==================== 领域隔离 @MapperScan 注册 ====================

    @Configuration
    @MapperScan(basePackages = "com.zhiwen.system.mapper", sqlSessionFactoryRef = "systemSqlSessionFactory")
    static class SystemMapperScanConfig {}

    @Configuration
    @MapperScan(basePackages = "com.zhiwen.education.mapper", sqlSessionFactoryRef = "educationSqlSessionFactory")
    static class EducationMapperScanConfig {}

    @Configuration
    @MapperScan(basePackages = "com.zhiwen.trade.mapper", sqlSessionFactoryRef = "tradeSqlSessionFactory")
    static class TradeMapperScanConfig {}

    @Configuration
    @MapperScan(basePackages = "com.zhiwen.customer.mapper", sqlSessionFactoryRef = "customerSqlSessionFactory")
    static class CustomerMapperScanConfig {}

    @Configuration
    @MapperScan(basePackages = "com.zhiwen.file.mapper", sqlSessionFactoryRef = "fileSqlSessionFactory")
    static class FileMapperScanConfig {}
}
