package com.schippernaasttilde.collab.shared.usecase;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * An interface in {@code application/port/in} that offers a use case. One class implements it,
 * named after it: {@code ManageCommentsHandler} for {@code ManageComments}.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface UseCase {}
