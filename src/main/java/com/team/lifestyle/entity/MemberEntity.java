package com.team.lifestyle.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.team.lifestyle.enums.MemberRole;
import com.team.lifestyle.enums.MemberStatus;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Table(name = "tblMember")
public class MemberEntity {
	@Id
	@SequenceGenerator(name = "seqMember", allocationSize = 1, sequenceName = "seqMember")
	@GeneratedValue(generator = "seqMember", strategy = GenerationType.SEQUENCE)
	private Long memberId;
	private String email;
	private String name;
	private String nickname;
	private String phone;
	private LocalDate birthDate;
	@Enumerated(EnumType.STRING)
	private MemberRole role;
	@Enumerated(EnumType.STRING)
	private MemberStatus status;
	private LocalDateTime termsAgreedAt;
	private LocalDateTime privacyAgreedAt;
	private String marketingAgreed;
	private LocalDateTime createdAt;
	private LocalDateTime updatedAt;
	private LocalDateTime withdrawnAt;
	private LocalDateTime lastLoginAt;

	// 내 정보 수정 (F-MYP-02). 소셜 계정·권한·상태는 여기서 못 바꾼다. 값 검사는 Service가 끝낸 뒤 호출
	// marketingAgreed가 null이면 그대로 둔다
	public void updateProfile(String email, String name, String nickname, String phone, LocalDate birthDate,
			Boolean marketingAgreed, LocalDateTime now) {
		this.email = email;
		this.name = name;
		this.nickname = nickname;
		this.phone = phone;
		this.birthDate = birthDate;
		if (marketingAgreed != null) {
			this.marketingAgreed = marketingAgreed ? "Y" : "N";
		}
		this.updatedAt = now;
	}

	// 관리자 회원 상태 변경 (F-ADM-09): 활성 ↔ 정지. 가능한지 검사는 Service가 끝낸 뒤 호출
	public void changeStatus(MemberStatus status, LocalDateTime now) {
		this.status = status;
		this.updatedAt = now;
	}

	// 회원 탈퇴 (F-MYP-05): 개인정보를 비우고 탈퇴 시각을 남긴다.
	// 행은 지우지 않는다 (주문·리뷰 기록이 회원 번호를 가리키므로). 닉네임도 비워서 다른 사람이 다시 쓸 수 있게 한다
	public void withdraw(LocalDateTime now) {
		this.email = null;
		this.name = null;
		this.nickname = null;
		this.phone = null;
		this.birthDate = null;
		this.marketingAgreed = "N";
		this.status = MemberStatus.WITHDRAWN;
		this.withdrawnAt = now;
		this.updatedAt = now;
	}
}
