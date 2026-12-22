package com.example.spendlog.auth;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.spendlog.auth.AuthService.IssuedTokens;
import com.example.spendlog.auth.dto.LoginRequest;
import com.example.spendlog.auth.dto.SignupRequest;
import com.example.spendlog.auth.dto.TokenResponse;
import com.example.spendlog.global.exception.BusinessException;
import com.example.spendlog.global.exception.ErrorCode;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

	private final AuthService authService;

	@PostMapping("/signup")
	@ResponseStatus(HttpStatus.CREATED)
	public void signup(@Valid @RequestBody SignupRequest request) {
		authService.signup(request);
	}

	@PostMapping("/login")
	public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
		return withTokens(authService.login(request));
	}

	@PostMapping("/refresh")
	public ResponseEntity<TokenResponse> refresh(
			@CookieValue(name = RefreshTokenCookie.NAME, required = false) String refreshToken) {
		if (refreshToken == null) {
			throw new BusinessException(ErrorCode.AUTH_INVALID_TOKEN);
		}
		return withTokens(authService.refresh(refreshToken));
	}

	@PostMapping("/logout")
	public ResponseEntity<Void> logout(
			@CookieValue(name = RefreshTokenCookie.NAME, required = false) String refreshToken) {
		if (refreshToken != null) {
			authService.logout(refreshToken);
		}
		return ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, RefreshTokenCookie.expired().toString())
				.build();
	}

	private ResponseEntity<TokenResponse> withTokens(IssuedTokens tokens) {
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, RefreshTokenCookie.of(tokens.refreshToken()).toString())
				.body(new TokenResponse(tokens.accessToken()));
	}

}
