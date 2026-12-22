package com.example.spendlog.global.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

@WebMvcTest(GlobalExceptionHandlerTest.StubController.class)
// 예외 응답 형식만 확인하므로 보안 필터는 뺀다.
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandlerTest.StubController.class)
class GlobalExceptionHandlerTest {

	@Autowired
	MockMvc mockMvc;

	@Test
	@DisplayName("BusinessException은 ErrorCode의 상태와 {code, message}로 응답한다")
	void business() throws Exception {
		mockMvc.perform(get("/stub/business"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
				.andExpect(jsonPath("$.message").value("요청한 대상을 찾을 수 없습니다."));
	}

	@Test
	@DisplayName("예상하지 못한 예외는 내부 메시지를 숨기고 500으로 응답한다")
	void unexpected() throws Exception {
		mockMvc.perform(get("/stub/unexpected"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
				.andExpect(jsonPath("$.message").value("서버 오류가 발생했습니다."));
	}

	@Test
	@DisplayName("요청 검증 실패는 어떤 필드가 잘못됐는지 알려 준다")
	void validation() throws Exception {
		mockMvc.perform(post("/stub").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.message").value("name: 이름은 필수입니다."));
	}

	@Test
	@DisplayName("깨진 JSON은 400 INVALID_INPUT으로 응답한다")
	void malformedJson() throws Exception {
		mockMvc.perform(post("/stub").contentType(MediaType.APPLICATION_JSON).content("{"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	@DisplayName("없는 경로는 404, 지원하지 않는 메서드는 405로 응답한다")
	void springMvcErrors() throws Exception {
		mockMvc.perform(get("/no-such-path"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
		mockMvc.perform(post("/stub/business"))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
	}

	@RestController
	static class StubController {

		record StubRequest(@NotBlank(message = "이름은 필수입니다.") String name) {
		}

		@GetMapping("/stub/business")
		void business() {
			throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
		}

		@GetMapping("/stub/unexpected")
		void unexpected() {
			throw new IllegalStateException("내부 정보");
		}

		@PostMapping("/stub")
		void create(@Valid @RequestBody StubRequest request) {
		}

	}

}
