package com.example.spendlog.auth;

import java.time.Duration;

import org.springframework.http.ResponseCookie;

public final class RefreshTokenCookie {

	public static final String NAME = "refresh_token";

	private RefreshTokenCookie() {
	}

	public static ResponseCookie of(String token) {
		return build(token, RefreshTokenService.VALIDITY);
	}

	public static ResponseCookie expired() {
		return build("", Duration.ZERO);
	}

	private static ResponseCookie build(String value, Duration maxAge) {
		return ResponseCookie.from(NAME, value)
				.httpOnly(true)
				.secure(true)
				.sameSite("Lax")
				.path("/api/v1/auth")
				.maxAge(maxAge)
				.build();
	}

}
