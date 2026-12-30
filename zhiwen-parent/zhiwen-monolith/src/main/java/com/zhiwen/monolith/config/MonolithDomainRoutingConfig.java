package com.zhiwen.monolith.config;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import javax.sql.DataSource;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanDefinitionHolder;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ContextAnnotationAutowireCandidateResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.interceptor.DefaultTransactionAttribute;
import org.springframework.transaction.interceptor.RuleBasedTransactionAttribute;
import org.springframework.transaction.interceptor.TransactionAttribute;
import org.springframework.transaction.interceptor.TransactionAttributeSource;
import org.springframework.util.StringUtils;

/**
 * 领域无侵入自动绑定（JdbcTemplate / DataSource 注入路由 + @Transactional 事务管理器路由）。
 *
 * <p>在不修改任何业务模块代码的前提下：
 * 1. com.zhiwen.customer.* 中注入的 JdbcTemplate 自动精准绑定 customerJdbcTemplate (zhiwen_customer)；
 * 2. com.zhiwen.education.* 中注入的 JdbcTemplate 自动精准绑定 educationJdbcTemplate (zhiwen_education)；
 * 3. com.zhiwen.trade.* 中注入的 JdbcTemplate 自动精准绑定 tradeJdbcTemplate (zhiwen_trade)；
 * 4. 所有未显式指定 qualifier 的 @Transactional 方法按目标类包名自动绑定对应领域的 DataSourceTransactionManager。</p>
 */
@Configuration
public class MonolithDomainRoutingConfig {

    static String resolveDomainPrefix(Class<?> targetClass) {
        if (targetClass == null) {
            return null;
        }
        String name = targetClass.getName();
        if (name.startsWith("com.zhiwen.education.")) {
            return "education";
        }
        if (name.startsWith("com.zhiwen.trade.")) {
            return "trade";
        }
        if (name.startsWith("com.zhiwen.customer.")) {
            return "customer";
        }
        if (name.startsWith("com.zhiwen.file.")) {
            return "file";
        }
        if (name.startsWith("com.zhiwen.system.") || name.startsWith("com.zhiwen.auth.")) {
            return "system";
        }
        return null;
    }

    @Bean
    public static BeanFactoryPostProcessor domainScopedJdbcAutowirePostProcessor() {
        return beanFactory -> {
            if (beanFactory instanceof DefaultListableBeanFactory dlbf) {
                dlbf.setAutowireCandidateResolver(new DomainScopedAutowireCandidateResolver());
            }
        };
    }

    @Bean
    public static BeanPostProcessor domainScopedTransactionAttributePostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
                if (bean instanceof TransactionAttributeSource source
                        && !(bean instanceof DomainRoutingTransactionAttributeSource)) {
                    return new DomainRoutingTransactionAttributeSource(source);
                }
                return bean;
            }
        };
    }

    static class DomainScopedAutowireCandidateResolver extends ContextAnnotationAutowireCandidateResolver {
        @Override
        public boolean isAutowireCandidate(BeanDefinitionHolder bdHolder, DependencyDescriptor descriptor) {
            boolean candidate = super.isAutowireCandidate(bdHolder, descriptor);
            if (!candidate || descriptor == null) {
                return candidate;
            }
            Class<?> depType = descriptor.getDependencyType();
            if (depType != JdbcTemplate.class && depType != DataSource.class) {
                return true;
            }
            // 若调用点显式标注了 @Qualifier，则尊重显式指定
            if (hasExplicitQualifier(descriptor)) {
                return true;
            }
            Class<?> owner = null;
            if (descriptor.getMember() != null) {
                owner = descriptor.getMember().getDeclaringClass();
            } else if (descriptor.getMethodParameter() != null) {
                owner = descriptor.getMethodParameter().getContainingClass();
            } else if (descriptor.getField() != null) {
                owner = descriptor.getField().getDeclaringClass();
            }
            String domain = resolveDomainPrefix(owner);
            if (domain == null) {
                return true;
            }
            String expectedBean = (depType == JdbcTemplate.class)
                    ? domain + "JdbcTemplate"
                    : domain + "DataSource";
            return expectedBean.equals(bdHolder.getBeanName());
        }

        private boolean hasExplicitQualifier(DependencyDescriptor descriptor) {
            if (descriptor.getAnnotations() == null) {
                return false;
            }
            for (var ann : descriptor.getAnnotations()) {
                if (ann.annotationType() == org.springframework.beans.factory.annotation.Qualifier.class) {
                    return true;
                }
            }
            return false;
        }
    }

    static class DomainRoutingTransactionAttributeSource implements TransactionAttributeSource {
        private final TransactionAttributeSource delegate;
        private final ConcurrentHashMap<String, TransactionAttribute> cache = new ConcurrentHashMap<>();

        DomainRoutingTransactionAttributeSource(TransactionAttributeSource delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean isCandidateClass(Class<?> targetClass) {
            return delegate.isCandidateClass(targetClass);
        }

        @Override
        public TransactionAttribute getTransactionAttribute(Method method, Class<?> targetClass) {
            TransactionAttribute attr = delegate.getTransactionAttribute(method, targetClass);
            if (attr == null) {
                return null;
            }
            if (attr instanceof DefaultTransactionAttribute dta && !StringUtils.hasText(dta.getQualifier())) {
                Class<?> effectiveClass = targetClass != null ? targetClass : method.getDeclaringClass();
                String domain = resolveDomainPrefix(effectiveClass);
                if (domain != null) {
                    String txManagerName = domain + "TransactionManager";
                    String cacheKey = effectiveClass.getName() + "#" + method.toGenericString() + "@" + txManagerName;
                    return cache.computeIfAbsent(cacheKey, k -> copyWithQualifier(dta, txManagerName));
                }
            }
            return attr;
        }

        private static TransactionAttribute copyWithQualifier(DefaultTransactionAttribute src, String qualifier) {
            if (src instanceof RuleBasedTransactionAttribute rba) {
                RuleBasedTransactionAttribute copy = new RuleBasedTransactionAttribute(rba);
                copy.setQualifier(qualifier);
                return copy;
            }
            DefaultTransactionAttribute copy = new DefaultTransactionAttribute(src);
            copy.setQualifier(qualifier);
            return copy;
        }
    }
}
