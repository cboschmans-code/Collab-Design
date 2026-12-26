package com.schippernaasttilde.collab.worker.config;

import com.schippernaasttilde.collab.worker.application.service.assetprocessing.AssetProcessingService;
import com.schippernaasttilde.collab.worker.application.service.retention.RetentionService;
import com.schippernaasttilde.collab.worker.domain.service.retention.RetentionSchedule;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;

/** What only the worker role needs. */
@Configuration(proxyBeanMethods = false)
@Profile("worker")
@EnableConfigurationProperties(WorkerProperties.class)
@Import({AssetProcessingService.class, RetentionService.class})
class WorkerConfiguration {

  @Bean
  RetentionSchedule retentionSchedule(WorkerProperties properties) {
    var retention = properties.retention();
    return new RetentionSchedule(
        Duration.ofDays(retention.softDeleteDays()),
        Duration.ofDays(retention.notificationsKeepDays()));
  }
}
