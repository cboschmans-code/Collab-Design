package com.schippernaasttilde.collab.assets.config;

import com.schippernaasttilde.collab.assets.application.service.CleanUpScansHandler;
import com.schippernaasttilde.collab.assets.application.service.ConfirmUploadHandler;
import com.schippernaasttilde.collab.assets.application.service.DeleteAssetHandler;
import com.schippernaasttilde.collab.assets.application.service.ReadAssetsHandler;
import com.schippernaasttilde.collab.assets.application.service.RecordProcessingResultHandler;
import com.schippernaasttilde.collab.assets.application.service.RequestUploadHandler;
import com.schippernaasttilde.collab.assets.domain.factory.AssetFactory;
import com.schippernaasttilde.collab.assets.domain.model.UploadPolicy;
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
  AssetFactory.class,
  RequestUploadHandler.class,
  ConfirmUploadHandler.class,
  DeleteAssetHandler.class,
  RecordProcessingResultHandler.class,
  CleanUpScansHandler.class,
  ReadAssetsHandler.class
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
