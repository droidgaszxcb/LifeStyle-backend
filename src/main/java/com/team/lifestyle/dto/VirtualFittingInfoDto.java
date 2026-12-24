package com.team.lifestyle.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@ToString
@AllArgsConstructor
public class VirtualFittingInfoDto {
	private Long optionId;
	private String fittingSlot;
	private String imagePath;
}
