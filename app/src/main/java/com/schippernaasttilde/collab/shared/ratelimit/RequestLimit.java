package com.schippernaasttilde.collab.shared.ratelimit;

import com.schippernaasttilde.collab.shared.security.CurrentUser;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Limits all REST calls of a user together, on top of the limits of single actions. Signing in has
 * no user yet, and the calls of other services are not under {@code /api}.
 */
@Component
@Profile("app")
class RequestLimit implements HandlerInterceptor, WebMvcConfigurer {

  private final RateLimits rateLimits;
  private final int perSecond;
  private final int burst;

  RequestLimit(
      RateLimits rateLimits,
      @Value("${collab.api.requests-per-second}") int perSecond,
      @Value("${collab.api.request-burst}") int burst) {
    this.rateLimits = rateLimits;
    this.perSecond = perSecond;
    this.burst = burst;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(this).addPathPatterns("/api/**");
  }

  @Override
  public boolean preHandle(
      HttpServletRequest request, HttpServletResponse response, Object handler) {
    // An answer that is written later comes by again.
    if (request.getDispatcherType() == DispatcherType.REQUEST
        && SecurityContextHolder.getContext().getAuthentication()
            instanceof JwtAuthenticationToken token) {
      var userId = CurrentUser.from(token.getToken()).id();
      rateLimits.check("requests", userId, perSecond, burst, Duration.ofSeconds(1));
    }
    return true;
  }
}
