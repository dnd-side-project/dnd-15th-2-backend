package com.dnd.qello.terms;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(value = "termsScheduleConfiguration", proxyBeanMethods = false)
@EnableConfigurationProperties(TermsProperties.class)
class TermsConfiguration {
}
