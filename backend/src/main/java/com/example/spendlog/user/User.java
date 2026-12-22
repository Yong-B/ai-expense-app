package com.example.spendlog.user;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users", uniqueConstraints = @UniqueConstraint(name = "uk_users_provider_provider_id",
		columnNames = { "provider", "provider_id" }))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String email;

	private String password;

	@Column(nullable = false, length = 30)
	private String nickname;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Provider provider;

	@Column(name = "provider_id", nullable = false)
	private String providerId;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private User(String email, String password, String nickname, Provider provider, String providerId) {
		this.email = email;
		this.password = password;
		this.nickname = nickname;
		this.provider = provider;
		this.providerId = providerId;
		this.createdAt = Instant.now();
	}

	// LOCAL은 providerId에 이메일을 넣어 (provider, provider_id) 유니크 키로 중복 가입을 막는다.
	public static User local(String email, String encodedPassword, String nickname) {
		return new User(email, encodedPassword, nickname, Provider.LOCAL, email);
	}

}
