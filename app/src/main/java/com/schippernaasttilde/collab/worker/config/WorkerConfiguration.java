package com.schippernaasttilde.collab.worker.config;

import com.schippernaasttilde.collab.worker.application.service.assetprocessing.AssetProcessingService;
import com.schippernaasttilde.collab.worker.application.service.canvasrender.CanvasRenderService;
import com.schippernaasttilde.collab.worker.application.service.notify.NotifierService;
import com.schippernaasttilde.collab.worker.application.service.push.PushDeliveryService;
import com.schippernaasttilde.collab.worker.application.service.retention.RetentionService;
import com.schippernaasttilde.collab.worker.application.service.search.SearchIndexingService;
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
  AssetProcessingService.class,
  SearchIndexingService.class,
  NotifierService.class,
  PushDeliveryService.class,
  CanvasRenderService.class,
  RetentionService.class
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
