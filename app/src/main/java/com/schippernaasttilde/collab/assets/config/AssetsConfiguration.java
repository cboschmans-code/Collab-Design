package com.schippernaasttilde.collab.assets.config;

import com.schippernaasttilde.collab.assets.application.service.AssetDeletionService;
import com.schippernaasttilde.collab.assets.application.service.AssetReadService;
import com.schippernaasttilde.collab.assets.application.service.ProcessingResultService;
import com.schippernaasttilde.collab.assets.application.service.UploadPolicy;
import com.schippernaasttilde.collab.assets.application.service.UploadService;
import com.schippernaasttilde.collab.assets.domain.service.QuotaPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;

/**
 * What only the app role needs. The module API, for attachments and retention, is found by
 * component scanning and exists in both roles.
 */
@Configuration(proxyBeanMethods = false)
@Profile("app")
@EnableConfigurationProperties(AssetsProperties.class)
@Import({
  UploadService.class,
  AssetReadService.class,
  AssetDeletionService.class,
  ProcessingResultService.class
})
class AssetsConfiguration {

  @Bean
  QuotaPolicy quotaPolicy(AssetsProperties properties) {
    return new QuotaPolicy(properties.workspaceQuotaBytes());
  }

  @Bean
  UploadPolicy uploadPolicy(AssetsProperties properties) {
    return new UploadPolicy(properties.maxSizeBytes(), properties.scanTimeout());
  }
}
