package com.schippernaasttilde.collab.worker.config;

import com.schippernaasttilde.collab.worker.application.service.assetprocessing.GiveUpOnAssetHandler;
import com.schippernaasttilde.collab.worker.application.service.assetprocessing.ProcessAssetHandler;
import com.schippernaasttilde.collab.worker.application.service.canvasrender.GiveUpOnExportHandler;
import com.schippernaasttilde.collab.worker.application.service.canvasrender.MakeNextThumbnailHandler;
import com.schippernaasttilde.collab.worker.application.service.canvasrender.PictureLinks;
import com.schippernaasttilde.collab.worker.application.service.canvasrender.RenderExportHandler;
import com.schippernaasttilde.collab.worker.application.service.canvasrender.ScheduleThumbnailHandler;
import com.schippernaasttilde.collab.worker.application.service.notify.NotificationDelivery;
import com.schippernaasttilde.collab.worker.application.service.notify.NotifyAboutCommentHandler;
import com.schippernaasttilde.collab.worker.application.service.notify.NotifyAboutMessageHandler;
import com.schippernaasttilde.collab.worker.application.service.notify.NotifyAboutSharedDocumentHandler;
import com.schippernaasttilde.collab.worker.application.service.push.DeliverPushHandler;
import com.schippernaasttilde.collab.worker.application.service.retention.RunRetentionHandler;
import com.schippernaasttilde.collab.worker.application.service.search.FileIndexing;
import com.schippernaasttilde.collab.worker.application.service.search.IndexDocumentHandler;
import com.schippernaasttilde.collab.worker.application.service.search.IndexEditedMessageHandler;
import com.schippernaasttilde.collab.worker.application.service.search.IndexMessageHandler;
import com.schippernaasttilde.collab.worker.application.service.search.IndexedText;
import com.schippernaasttilde.collab.worker.application.service.search.RemoveFromIndexHandler;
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
  GiveUpOnAssetHandler.class,
  IndexedText.class,
  FileIndexing.class,
  IndexMessageHandler.class,
  IndexEditedMessageHandler.class,
  IndexDocumentHandler.class,
  RemoveFromIndexHandler.class,
  NotificationDelivery.class,
  NotifyAboutMessageHandler.class,
  NotifyAboutSharedDocumentHandler.class,
  NotifyAboutCommentHandler.class,
  DeliverPushHandler.class,
  PictureLinks.class,
  ScheduleThumbnailHandler.class,
  MakeNextThumbnailHandler.class,
  RenderExportHandler.class,
  GiveUpOnExportHandler.class,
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
