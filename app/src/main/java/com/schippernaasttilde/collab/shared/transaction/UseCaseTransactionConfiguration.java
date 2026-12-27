package com.schippernaasttilde.collab.shared.transaction;

import com.emedina.transactional.support.SpringTransactionAnnotationParserWithEither;
import com.emedina.transactional.support.TransactionInterceptorWithEither;
import org.springframework.aop.Advisor;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.BeanFactoryTransactionAttributeSourceAdvisor;
import org.springframework.transaction.interceptor.TransactionAttributeSource;

/**
 * Registers the interceptor behind {@link UseCaseTransaction}.
 *
 * <p>The library's own configuration class adds a second {@code
 * AnnotationTransactionAttributeSource} bean, which stops Spring Boot from starting. Here the
 * attribute source is therefore not a bean.
 */
@Configuration(proxyBeanMethods = false)
@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
class UseCaseTransactionConfiguration {

  private static final TransactionAttributeSource ATTRIBUTES = attributes();

  /** Like Spring's own, this also covers methods that are not public. */
  private static TransactionAttributeSource attributes() {
    var attributes =
        new AnnotationTransactionAttributeSource(new SpringTransactionAnnotationParserWithEither());
    attributes.setPublicMethodsOnly(false);
    return attributes;
  }

  @Bean
  @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
  static TransactionInterceptorWithEither useCaseTransactionInterceptor() {
    var interceptor = new TransactionInterceptorWithEither();
    interceptor.setTransactionAttributeSource(ATTRIBUTES);
    return interceptor;
  }

  @Bean
  @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
  static Advisor useCaseTransactionAdvisor(TransactionInterceptorWithEither interceptor) {
    var advisor = new BeanFactoryTransactionAttributeSourceAdvisor();
    advisor.setTransactionAttributeSource(ATTRIBUTES);
    advisor.setAdvice(interceptor);
    return advisor;
  }
}
