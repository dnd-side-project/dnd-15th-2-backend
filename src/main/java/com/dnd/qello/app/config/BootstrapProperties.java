package com.dnd.qello.app.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("qello.app.bootstrap")
public record BootstrapProperties(@DefaultValue("PT60S") Duration cacheTtl) {

	public BootstrapProperties {
		if (cacheTtl.isNegative() || cacheTtl.compareTo(Duration.ofSeconds(60)) > 0) {
			throw new IllegalArgumentException("qello.app.bootstrap.cache-ttl must be between PT0S and PT60S");
		}
	}
}
