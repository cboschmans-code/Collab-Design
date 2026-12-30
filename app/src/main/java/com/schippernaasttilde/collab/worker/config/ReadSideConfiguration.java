package com.schippernaasttilde.collab.worker.config;

import com.schippernaasttilde.collab.worker.application.service.notify.AddBrowserHandler;
import com.schippernaasttilde.collab.worker.application.service.notify.ChangeNotificationSettingsHandler;
import com.schippernaasttilde.collab.worker.application.service.notify.MarkAllNotificationsReadHandler;
import com.schippernaasttilde.collab.worker.application.service.notify.MarkNotificationsReadHandler;
import com.schippernaasttilde.collab.worker.application.service.notify.QueryNotificationsHandler;
import com.schippernaasttilde.collab.worker.application.service.notify.RemoveBrowserHandler;
import com.schippernaasttilde.collab.worker.application.service.search.SearchContentHandler;
import com.schippernaasttilde.collab.worker.domain.model.notify.PushServices;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;

/** What only the app role needs: the search and notification APIs. */
@Configuration(proxyBeanMethods = false)
@Profile("app")
@EnableConfigurationProperties(PushProperties.class)
@Import({
  SearchContentHandler.class,
  QueryNotificationsHandler.class,
  MarkNotificationsReadHandler.class,
  MarkAllNotificationsReadHandler.class,
  ChangeNotificationSettingsHandler.class,
  AddBrowserHandler.class,
  RemoveBrowserHandler.class
})
class ReadSideConfiguration {

  @Bean
  PushServices pushServices(PushProperties properties) {
    return new PushServices(properties.serviceHosts());
  }
}
