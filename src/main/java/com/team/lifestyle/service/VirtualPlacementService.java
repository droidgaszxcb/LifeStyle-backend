package com.team.lifestyle.service;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.team.lifestyle.dto.VirtualPlacementOptionDto;
import com.team.lifestyle.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class VirtualPlacementService {

	private final ProductRepository productRepository;

	@Value("${app.image.base-url}")
	private String imageBaseUrl;

	@Transactional(readOnly = true)
	public List<VirtualPlacementOptionDto> getPlacementOptions() {

		List<VirtualPlacementOptionDto> options = productRepository.findPlacementOptions(imageBaseUrl);

		return options;
    }

}
