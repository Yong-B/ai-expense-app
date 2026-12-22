package com.example.spendlog.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.example.spendlog.TestcontainersConfiguration;
import com.example.spendlog.user.User;
import com.example.spendlog.user.UserRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AuthIntegrationTest {

	private static final String EMAIL = "user@example.com";
	private static final String PASSWORD = "password1!";

	@Autowired
	MockMvc mockMvc;

	@Autowired
	UserRepository userRepository;

	@Autowired
	RefreshTokenRepository refreshTokenRepository;

	@BeforeEach
	void setUp() {
		refreshTokenRepository.deleteAll();
		userRepository.deleteAll();
	}

	@Test
	@DisplayName("가입하고 로그인하면 액세스 토큰으로 내 정보를 조회할 수 있다")
	void signupLoginMe() throws Exception {
		signup(EMAIL).andExpect(status().isCreated());
		User saved = userRepository.findAll().getFirst();
		assertThat(saved.getPassword()).isNotEqualTo(PASSWORD);

		MvcResult login = login(PASSWORD).andExpect(status().isOk()).andReturn();
		mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken(login)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value(EMAIL))
				.andExpect(jsonPath("$.password").doesNotExist());
	}

	@Test
	@DisplayName("대소문자만 다른 이메일도 중복 가입으로 막는다")
	void duplicatedEmail() throws Exception {
		signup(EMAIL).andExpect(status().isCreated());
		signup("USER@example.com").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("AUTH_EMAIL_DUPLICATED"));
	}

	@Test
	@DisplayName("같은 이메일로 동시에 가입해도 한 명만 가입된다")
	void concurrentSignup() throws Exception {
		assertThat(runTogether(() -> signup(EMAIL).andReturn().getResponse().getStatus()))
				.containsExactlyInAnyOrder(201, 409);
		assertThat(userRepository.count()).isEqualTo(1);
	}

	@Test
	@DisplayName("비밀번호가 틀리거나 없는 이메일이면 같은 에러로 응답한다")
	void loginFailed() throws Exception {
		login(PASSWORD).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_LOGIN_FAILED"));
		signup(EMAIL);
		login("wrong-password").andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_LOGIN_FAILED"));
	}

	@Test
	@DisplayName("리프레시 쿠키는 보안 속성을 갖고 DB에는 해시만 저장된다")
	void refreshCookie() throws Exception {
		Cookie cookie = signupAndLogin();
		assertThat(cookie.isHttpOnly()).isTrue();
		assertThat(cookie.getSecure()).isTrue();
		assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
		assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
		assertThat(refreshTokenRepository.findAll()).singleElement()
				.satisfies(token -> assertThat(token.getTokenHash())
						.isEqualTo(RefreshTokenService.hash(cookie.getValue()))
						.isNotEqualTo(cookie.getValue()));
	}

	@Test
	@DisplayName("재발급하면 토큰이 교체되고, 이미 쓴 토큰이 다시 오면 새 토큰까지 폐기된다")
	void rotationAndReuse() throws Exception {
		Cookie first = signupAndLogin();
		Cookie second = refreshCookie(refresh(first).andExpect(status().isOk()).andReturn());
		assertThat(second.getValue()).isNotEqualTo(first.getValue());

		refresh(first).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_REFRESH_REUSED"));
		refresh(second).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_INVALID_TOKEN"));
		assertThat(refreshTokenRepository.count()).isZero();
	}

	@Test
	@DisplayName("같은 토큰으로 동시에 재발급하면 한 요청만 성공한다")
	void concurrentRefresh() throws Exception {
		Cookie cookie = signupAndLogin();
		assertThat(runTogether(() -> refresh(cookie).andReturn().getResponse().getStatus()))
				.containsExactlyInAnyOrder(200, 401);
	}

	@Test
	@DisplayName("만료된 리프레시 토큰은 AUTH_EXPIRED_TOKEN이다")
	void expiredRefreshToken() throws Exception {
		signup(EMAIL);
		User user = userRepository.findAll().getFirst();
		refreshTokenRepository.save(
				new RefreshToken(user, RefreshTokenService.hash("expired"), Instant.now().minusSeconds(1)));
		refresh(new Cookie(RefreshTokenCookie.NAME, "expired")).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_EXPIRED_TOKEN"));
	}

	@Test
	@DisplayName("로그아웃하면 쿠키가 지워지고 그 토큰으로 재발급할 수 없다")
	void logout() throws Exception {
		Cookie cookie = signupAndLogin();
		mockMvc.perform(post("/api/v1/auth/logout").cookie(cookie))
				.andExpect(status().isNoContent())
				.andExpect(cookie().maxAge(RefreshTokenCookie.NAME, 0));
		refresh(cookie).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("토큰이 없거나 잘못되면 {code, message} 형식의 401로 응답한다")
	void unauthenticated() throws Exception {
		mockMvc.perform(get("/api/v1/users/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_INVALID_TOKEN"))
				.andExpect(jsonPath("$.message").value("유효하지 않은 토큰입니다."));
		mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer broken"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1/auth/refresh")).andExpect(status().isUnauthorized());
	}

	private ResultActions signup(String email) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
				{"email": "%s", "password": "%s", "nickname": "테스터"}""".formatted(email, PASSWORD)));
	}

	private ResultActions login(String password) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
				{"email": "%s", "password": "%s"}""".formatted(EMAIL, password)));
	}

	private ResultActions refresh(Cookie cookie) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/refresh").cookie(cookie));
	}

	private Cookie signupAndLogin() throws Exception {
		signup(EMAIL).andExpect(status().isCreated());
		return refreshCookie(login(PASSWORD).andExpect(status().isOk()).andReturn());
	}

	private Cookie refreshCookie(MvcResult result) {
		return result.getResponse().getCookie(RefreshTokenCookie.NAME);
	}

	private String accessToken(MvcResult result) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
	}

	private List<Integer> runTogether(Callable<Integer> task) throws Exception {
		try (var executor = Executors.newFixedThreadPool(2)) {
			var futures = executor.invokeAll(List.of(task, task));
			return List.of(futures.get(0).get(), futures.get(1).get());
		}
	}

}
