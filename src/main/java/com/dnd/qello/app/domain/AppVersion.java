package com.dnd.qello.app.domain;

import java.util.regex.Pattern;

import com.dnd.qello.app.error.AppErrorCode;
import com.dnd.qello.app.error.AppException;

public record AppVersion(int major, int minor, int patch) implements Comparable<AppVersion> {

	private static final Pattern FORMAT = Pattern.compile("([0-9]+)\\.([0-9]+)\\.([0-9]+)");

	public AppVersion {
		if (major < 0 || minor < 0 || patch < 0) {
			throw invalid("version");
		}
	}

	public static AppVersion parse(String value, String field) {
		if (value == null) {
			throw invalid(field);
		}
		var matcher = FORMAT.matcher(value);
		if (!matcher.matches()) {
			throw invalid(field);
		}
		try {
			return new AppVersion(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
					Integer.parseInt(matcher.group(3)));
		} catch (NumberFormatException e) {
			throw invalid(field);
		}
	}

	@Override
	public int compareTo(AppVersion other) {
		int comparison = Integer.compare(major, other.major);
		if (comparison != 0) {
			return comparison;
		}
		comparison = Integer.compare(minor, other.minor);
		return comparison != 0 ? comparison : Integer.compare(patch, other.patch);
	}

	@Override
	public String toString() {
		return major + "." + minor + "." + patch;
	}

	private static AppException invalid(String field) {
		return new AppException(AppErrorCode.INVALID_VERSION, field,
				"0 이상 2147483647 이하의 정수 세 개를 점으로 구분해야 합니다.");
	}
}
