package com.team.lifestyle.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@ToString
public class VirtualFittingStatusDto {
    //private Long taskId;
	private String requestKey;
    private String status;
    private String imageUrl;
}
