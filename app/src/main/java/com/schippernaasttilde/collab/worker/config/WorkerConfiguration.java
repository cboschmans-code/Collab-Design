package com.schippernaasttilde.collab.worker.config;

import com.schippernaasttilde.collab.worker.application.service.assetprocessing.ProcessAssetHandler;
import com.schippernaasttilde.collab.worker.application.service.canvasrender.RenderCanvasHandler;
import com.schippernaasttilde.collab.worker.application.service.notify.NotifyHandler;
import com.schippernaasttilde.collab.worker.application.service.push.DeliverPushHandler;
import com.schippernaasttilde.collab.worker.application.service.retention.RunRetentionHandler;
import com.schippernaasttilde.collab.worker.application.service.search.IndexContentHandler;
import com.schippernaasttilde.collab.worker.domain.service.retention.RetentionSchedule;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** What only the worker role needs. */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
@EnableConfigurationProperties({WorkerProperties.class, PushProperties.class})
@Import({
  ProcessAssetHandler.class,
  IndexContentHandler.class,
  NotifyHandler.class,
  DeliverPushHandler.class,
  RenderCanvasHandler.class,
  RunRetentionHandler.class
})
class WorkerConfiguration {

  @Bean
  ThreadPoolTaskScheduler thumbnailScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix("thumbnails-");
    return scheduler;
  }

  @Bean
  RetentionSchedule retentionSchedule(WorkerProperties properties) {
    var retention = properties.retention();
    return new RetentionSchedule(
        Duration.ofDays(retention.softDeleteDays()),
        Duration.ofDays(retention.notificationsKeepDays()));
  }
}
