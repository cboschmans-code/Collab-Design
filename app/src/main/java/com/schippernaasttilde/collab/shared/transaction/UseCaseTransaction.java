package com.schippernaasttilde.collab.shared.transaction;

import com.emedina.sharedkernel.transactional.Transactional;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * For use cases that write and return {@code Either}: a {@code Left} rolls the transaction back.
 * Spring's own {@code @Transactional} would commit it.
 *
 * <p>Keep {@code Object.class}. Naming a sealed interface here makes the library throw a
 * NullPointerException and leave the transaction open.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Transactional(rollbackForWithEither = Object.class)
public @interface UseCaseTransaction {}
