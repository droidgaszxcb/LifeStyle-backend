package com.team.lifestyle.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class VirtualPlacementStatusDto {
	private String requestKey;
	private String status;
	private String resultUrl;
	private String message;
}
