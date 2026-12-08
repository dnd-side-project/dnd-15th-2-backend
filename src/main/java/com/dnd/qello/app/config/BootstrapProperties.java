package com.dnd.qello.app.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("qello.app.bootstrap")
public record BootstrapProperties(@DefaultValue("PT60S") Duration cacheTtl) {

	public BootstrapProperties {
		if (cacheTtl.isNegative()) {
			throw new IllegalArgumentException("qello.app.bootstrap.cache-ttl must not be negative");
		}
	}
}
