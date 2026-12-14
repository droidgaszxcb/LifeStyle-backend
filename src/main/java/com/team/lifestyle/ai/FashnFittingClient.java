package com.team.lifestyle.ai;

import java.nio.file.Path;
import java.util.List;

import org.springframework.ai.image.ImageResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.team.lifestyle.dto.VirtualFittingInfoDto;
import com.team.lifestyle.dto.VirtualFittingRequest;

@Component
@ConditionalOnProperty(name = "app.ai.fitting.provider", havingValue = "fashn")
public class FashnFittingClient implements VirtualFittingClient{

	@Override
	public FittingResult generate(Path personImagePath, List<VirtualFittingInfoDto> items) {
		// TODO Auto-generated method stub
		return null;
	}

}
