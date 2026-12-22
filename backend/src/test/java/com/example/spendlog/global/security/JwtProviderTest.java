package com.example.spendlog.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.example.spendlog.global.exception.BusinessException;
import com.example.spendlog.global.exception.ErrorCode;

class JwtProviderTest {

	private final JwtProvider jwtProvider = new JwtProvider("unit-test-secret-unit-test-secret-01");

	@Test
	@DisplayName("발급한 토큰에서 사용자 ID를 꺼낸다")
	void roundTrip() {
		assertThat(jwtProvider.parseUserId(jwtProvider.createAccessToken(42L))).isEqualTo(42L);
	}

	@Test
	@DisplayName("만료된 토큰은 AUTH_EXPIRED_TOKEN이다")
	void expired() {
		String token = jwtProvider.createAccessToken(1L, Instant.now().minus(JwtProvider.VALIDITY).minusSeconds(1));
		assertError(() -> jwtProvider.parseUserId(token), ErrorCode.AUTH_EXPIRED_TOKEN);
	}

	@Test
	@DisplayName("다른 키로 서명했거나 형식이 깨진 토큰은 AUTH_INVALID_TOKEN이다")
	void invalid() {
		String forged = new JwtProvider("another-secret-another-secret-012345").createAccessToken(1L);
		assertError(() -> jwtProvider.parseUserId(forged), ErrorCode.AUTH_INVALID_TOKEN);
		assertError(() -> jwtProvider.parseUserId("not-a-jwt"), ErrorCode.AUTH_INVALID_TOKEN);
	}

	@Test
	@DisplayName("32바이트보다 짧은 비밀키로는 시작하지 않는다")
	void shortSecret() {
		assertThatThrownBy(() -> new JwtProvider("short")).isInstanceOf(IllegalStateException.class);
	}

	private void assertError(ThrowingCallable callable, ErrorCode expected) {
		assertThatThrownBy(callable).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}

}
