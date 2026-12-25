package com.schippernaasttilde.collab.shared.redis;

import io.lettuce.core.resource.Transports;
import io.netty.channel.socket.SocketChannel;
import io.netty.resolver.dns.DnsAddressResolverGroup;
import io.netty.resolver.dns.DnsNameResolverBuilder;
import org.springframework.boot.data.redis.autoconfigure.ClientResourcesBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Lettuce's own resolver keeps an address for as long as the DNS server says, which is 10 minutes
 * in Docker. Redis can come back on another address after a restart, so ask again much sooner.
 */
@Configuration(proxyBeanMethods = false)
class RedisDnsConfiguration {

  private static final int MAX_TTL_SECONDS = 10;

  @Bean
  ClientResourcesBuilderCustomizer shortDnsCache() {
    return resources ->
        resources.addressResolverGroup(
            new DnsAddressResolverGroup(
                new DnsNameResolverBuilder()
                    .datagramChannelType(Transports.datagramChannelClass())
                    .socketChannelType(
                        Transports.socketChannelClass().asSubclass(SocketChannel.class))
                    .ttl(0, MAX_TTL_SECONDS)));
  }
}
