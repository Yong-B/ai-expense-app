package com.example.spendlog.user;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.spendlog.global.exception.BusinessException;
import com.example.spendlog.global.exception.ErrorCode;
import com.example.spendlog.user.dto.UserResponse;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

	private final UserRepository userRepository;

	public UserResponse getMe(Long userId) {
		return userRepository.findById(userId)
				.map(UserResponse::from)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_INVALID_TOKEN));
	}

}
