package com.example.spendlog.user.dto;

import com.example.spendlog.user.Provider;
import com.example.spendlog.user.User;

public record UserResponse(Long id, String email, String nickname, Provider provider) {

	public static UserResponse from(User user) {
		return new UserResponse(user.getId(), user.getEmail(), user.getNickname(), user.getProvider());
	}

}
