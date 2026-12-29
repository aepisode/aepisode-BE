package org.sopt.aepisode.auth.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "auth.apple", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(AppleProperties.class)
public class AppleConfig {
}
