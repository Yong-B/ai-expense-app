package com.example.spendlog.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SignupRequest(
		@NotBlank(message = "이메일은 필수입니다.")
		@Email(message = "이메일 형식이 올바르지 않습니다.")
		@Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
		String email,

		// BCrypt는 72바이트까지만 처리하므로 ASCII 64자로 제한한다.
		@NotNull(message = "비밀번호는 필수입니다.")
		@Pattern(regexp = "[\\x21-\\x7E]{8,64}", message = "비밀번호는 영문·숫자·특수문자 8~64자여야 합니다.")
		String password,

		@NotBlank(message = "닉네임은 필수입니다.")
		@Size(max = 30, message = "닉네임은 30자 이하여야 합니다.")
		String nickname) {
}
