package com.dnd.qello.terms;

import java.time.Instant;

public record TermsRevision(String version, Instant effectiveAt, String url, boolean requiresReconsent) {
}
