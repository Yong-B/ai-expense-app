package com.example.spendlog.global.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import com.example.spendlog.global.exception.BusinessException;
import com.example.spendlog.global.exception.ErrorCode;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

@Component
public class JwtProvider {

	static final Duration VALIDITY = Duration.ofMinutes(30);

	private static final int MIN_SECRET_BYTES = 32;

	private final NimbusJwtEncoder encoder;
	private final NimbusJwtDecoder decoder;

	public JwtProvider(@Value("${app.jwt.secret}") String secret) {
		byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
		if (keyBytes.length < MIN_SECRET_BYTES) {
			throw new IllegalStateException("JWT_SECRET은 32바이트 이상이어야 합니다.");
		}
		SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");
		this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
		this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		// 만료를 위조와 구분해 응답하려고 만료 검사는 parseUserId에서 직접 한다.
		this.decoder.setJwtValidator(jwt -> OAuth2TokenValidatorResult.success());
	}

	public String createAccessToken(Long userId) {
		return createAccessToken(userId, Instant.now());
	}

	String createAccessToken(Long userId, Instant issuedAt) {
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.subject(userId.toString())
				.issuedAt(issuedAt)
				.expiresAt(issuedAt.plus(VALIDITY))
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	public Long parseUserId(String token) {
		Jwt jwt;
		Long userId;
		try {
			jwt = decoder.decode(token);
			userId = Long.valueOf(jwt.getSubject());
		}
		catch (JwtException | NumberFormatException e) {
			throw new BusinessException(ErrorCode.AUTH_INVALID_TOKEN);
		}
		if (jwt.getExpiresAt() == null) {
			throw new BusinessException(ErrorCode.AUTH_INVALID_TOKEN);
		}
		if (!jwt.getExpiresAt().isAfter(Instant.now())) {
			throw new BusinessException(ErrorCode.AUTH_EXPIRED_TOKEN);
		}
		return userId;
	}

}
