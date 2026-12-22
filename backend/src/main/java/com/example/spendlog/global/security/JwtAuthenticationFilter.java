package com.example.spendlog.global.security;

import java.io.IOException;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.example.spendlog.global.exception.BusinessException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

// 빈으로 등록하면 서블릿 필터로도 중복 등록되므로 SecurityConfig에서 직접 생성한다.
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	static final String ERROR_CODE_ATTRIBUTE = JwtAuthenticationFilter.class.getName() + ".errorCode";

	private static final String BEARER = "Bearer ";

	private final JwtProvider jwtProvider;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header != null && header.startsWith(BEARER)) {
			try {
				LoginUser loginUser = new LoginUser(jwtProvider.parseUserId(header.substring(BEARER.length())));
				SecurityContext context = SecurityContextHolder.createEmptyContext();
				context.setAuthentication(
						UsernamePasswordAuthenticationToken.authenticated(loginUser, null, List.of()));
				SecurityContextHolder.setContext(context);
			}
			catch (BusinessException e) {
				// 공개 API는 잘못된 토큰이 있어도 통과시키고, 응답은 진입점에서 만든다.
				request.setAttribute(ERROR_CODE_ATTRIBUTE, e.getErrorCode());
			}
		}
		chain.doFilter(request, response);
	}

}
