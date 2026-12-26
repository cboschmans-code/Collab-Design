package com.schippernaasttilde.collab.worker;

import com.schippernaasttilde.collab.CollabApplication;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

/** A worker next to the app of a test, with the same database, Redis, Kafka and storage. */
public final class WorkerInstance {

  private static final List<String> SHARED =
      List.of(
          "REDIS_SENTINELS",
          "REDIS_MASTER",
          "KAFKA_BOOTSTRAP",
          "SCHEMA_REGISTRY_URL",
          "S3_ENDPOINT",
          "S3_REGION",
          "S3_ACCESS_KEY",
          "S3_SECRET_KEY",
          "WORKER_TMP_DIR",
          "VAPID_PUBLIC_KEY",
          "VAPID_PRIVATE_KEY",
          "VAPID_SUBJECT");

  private WorkerInstance() {}

  /**
   * @param more arguments, which win from the shared ones
   */
  public static ConfigurableApplicationContext start(
      ApplicationContext app, List<String> more, Consumer<GenericApplicationContext> beans) {
    var arguments = new ArrayList<String>();
    for (var it : SHARED) {
      if (more.stream().noneMatch(argument -> argument.startsWith("--" + it + "="))) {
        arguments.add("--" + it + "=" + app.getEnvironment().getProperty(it));
      }
    }
    arguments.addAll(
        List.of("--COLLAB_ROLE=worker", "--server.port=0", "--management.server.port=0"));
    arguments.addAll(more);
    return new SpringApplicationBuilder(CollabApplication.class)
        .initializers(context -> {
          var registry = (GenericApplicationContext) context;
          registry.registerBean(
              JdbcConnectionDetails.class, () -> app.getBean(JdbcConnectionDetails.class));
          registry.registerBean(
              DataRedisConnectionDetails.class,
              () -> app.getBean(DataRedisConnectionDetails.class));
          beans.accept(registry);
        })
        .run(arguments.toArray(String[]::new));
  }
}
