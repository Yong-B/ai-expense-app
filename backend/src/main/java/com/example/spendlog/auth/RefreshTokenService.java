package com.example.spendlog.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.spendlog.global.exception.BusinessException;
import com.example.spendlog.global.exception.ErrorCode;
import com.example.spendlog.user.User;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

	public static final Duration VALIDITY = Duration.ofDays(14);

	private static final int TOKEN_BYTES = 32;

	private final RefreshTokenRepository refreshTokenRepository;
	private final SecureRandom secureRandom = new SecureRandom();

	public record Rotated(Long userId, String refreshToken) {
	}

	@Transactional
	public String issue(User user) {
		byte[] bytes = new byte[TOKEN_BYTES];
		secureRandom.nextBytes(bytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		refreshTokenRepository.save(new RefreshToken(user, hash(token), Instant.now().plus(VALIDITY)));
		return token;
	}

	// 재사용 감지 시 예외를 던져도 토큰 폐기는 커밋되어야 하므로 롤백하지 않는다.
	@Transactional(noRollbackFor = BusinessException.class)
	public Rotated rotate(String token) {
		RefreshToken current = refreshTokenRepository.findByTokenHashForUpdate(hash(token))
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_INVALID_TOKEN));
		User user = current.getUser();
		if (current.isUsed()) {
			refreshTokenRepository.deleteAllByUserId(user.getId());
			throw new BusinessException(ErrorCode.AUTH_REFRESH_REUSED);
		}
		if (current.isExpired()) {
			throw new BusinessException(ErrorCode.AUTH_EXPIRED_TOKEN);
		}
		current.markUsed();
		return new Rotated(user.getId(), issue(user));
	}

	@Transactional
	public void revoke(String token) {
		refreshTokenRepository.deleteByTokenHash(hash(token));
	}

	static String hash(String token) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

}
