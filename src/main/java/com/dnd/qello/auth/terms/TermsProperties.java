package com.dnd.qello.auth.terms;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "qello.terms")
public record TermsProperties(String serviceCurrentVersion, String privacyCurrentVersion) {
}
