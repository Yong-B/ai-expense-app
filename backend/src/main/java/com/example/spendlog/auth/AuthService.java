package com.example.spendlog.auth;

import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.spendlog.auth.dto.LoginRequest;
import com.example.spendlog.auth.dto.SignupRequest;
import com.example.spendlog.global.exception.BusinessException;
import com.example.spendlog.global.exception.ErrorCode;
import com.example.spendlog.global.security.JwtProvider;
import com.example.spendlog.user.Provider;
import com.example.spendlog.user.User;
import com.example.spendlog.user.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthService {

	private final UserRepository userRepository;
	private final RefreshTokenService refreshTokenService;
	private final PasswordEncoder passwordEncoder;
	private final JwtProvider jwtProvider;

	public record IssuedTokens(String accessToken, String refreshToken) {
	}

	@Transactional
	public void signup(SignupRequest request) {
		String email = normalize(request.email());
		if (userRepository.existsByProviderAndProviderId(Provider.LOCAL, email)) {
			throw new BusinessException(ErrorCode.AUTH_EMAIL_DUPLICATED);
		}
		User user = User.local(email, passwordEncoder.encode(request.password()), request.nickname().strip());
		try {
			userRepository.saveAndFlush(user);
		}
		catch (DataIntegrityViolationException e) {
			// 동시에 가입하면 위 조회를 통과할 수 있어 유니크 키 위반도 중복으로 처리한다.
			throw new BusinessException(ErrorCode.AUTH_EMAIL_DUPLICATED);
		}
	}

	@Transactional
	public IssuedTokens login(LoginRequest request) {
		User user = userRepository.findByProviderAndProviderId(Provider.LOCAL, normalize(request.email()))
				.filter(found -> passwordEncoder.matches(request.password(), found.getPassword()))
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_LOGIN_FAILED));
		return new IssuedTokens(jwtProvider.createAccessToken(user.getId()), refreshTokenService.issue(user));
	}

	public IssuedTokens refresh(String refreshToken) {
		RefreshTokenService.Rotated rotated = refreshTokenService.rotate(refreshToken);
		return new IssuedTokens(jwtProvider.createAccessToken(rotated.userId()), rotated.refreshToken());
	}

	public void logout(String refreshToken) {
		refreshTokenService.revoke(refreshToken);
	}

	private String normalize(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

}
