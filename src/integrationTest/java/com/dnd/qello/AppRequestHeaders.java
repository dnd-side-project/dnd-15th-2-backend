/**
 * Created at: 2027-01-02T14:56:50+09:00
 * Source scenario: TEST-PLAN-GH-479-APP-VERSION-GATE-INT-014
 */
package com.dnd.qello;

import java.net.http.HttpRequest;

import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

public final class AppRequestHeaders {

	static final String PLATFORM = "X-App-Platform";
	static final String VERSION = "X-App-Version";
	private static final String SUPPORTED = "2.0.0";

	private AppRequestHeaders() {
	}

	public static RequestPostProcessor android() {
		return supported("ANDROID");
	}

	static RequestPostProcessor ios() {
		return supported("IOS");
	}

	static HttpRequest.Builder ios(HttpRequest.Builder request) {
		return request.header(PLATFORM, "IOS").header(VERSION, SUPPORTED);
	}

	static HttpHeaders androidHttpHeaders() {
		var headers = new HttpHeaders();
		headers.set(PLATFORM, "ANDROID");
		headers.set(VERSION, SUPPORTED);
		return headers;
	}

	private static RequestPostProcessor supported(String platform) {
		return request -> {
			request.addHeader(PLATFORM, platform);
			request.addHeader(VERSION, SUPPORTED);
			return request;
		};
	}
}
