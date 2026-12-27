package com.schippernaasttilde.collab.shared.transaction;

import com.emedina.sharedkernel.transactional.Transactional;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.core.annotation.AliasFor;

/**
 * The only transaction annotation for the application layer, whatever a method returns. A {@code
 * Left} rolls the transaction back, where Spring's own {@code @Transactional} would commit it.
 *
 * <p>Keep {@code Object.class}. Naming a sealed interface here makes the library throw a
 * NullPointerException and leave the transaction open.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Transactional(rollbackForWithEither = Object.class)
public @interface UseCaseTransaction {

  @AliasFor(annotation = Transactional.class, attribute = "readOnly")
  boolean readOnly() default false;
}
