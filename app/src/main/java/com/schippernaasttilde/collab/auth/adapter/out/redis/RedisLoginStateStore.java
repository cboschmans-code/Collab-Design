package com.schippernaasttilde.collab.auth.adapter.out.redis;

import com.schippernaasttilde.collab.auth.application.port.out.LoginStateStore;
import java.time.Duration;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@Profile("app")
class RedisLoginStateStore implements LoginStateStore {

  private static final Duration TIME_TO_LIVE = Duration.ofMinutes(10);

  private final StringRedisTemplate redis;
  private final JsonMapper json;

  RedisLoginStateStore(StringRedisTemplate redis, JsonMapper json) {
    this.redis = redis;
    this.json = json;
  }

  @Override
  public void put(String state, LoginState login) {
    redis.opsForValue().set(key(state), json.writeValueAsString(login), TIME_TO_LIVE);
  }

  @Override
  public Optional<LoginState> take(String state) {
    return Optional.ofNullable(redis.opsForValue().getAndDelete(key(state)))
        .map(it -> json.readValue(it, LoginState.class));
  }

  private static String key(String state) {
    return "collab:auth:login:" + state;
  }
}
