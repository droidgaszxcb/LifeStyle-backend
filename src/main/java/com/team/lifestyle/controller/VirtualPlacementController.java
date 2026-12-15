package com.team.lifestyle.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.VirtualPlacementOptionDto;
import com.team.lifestyle.dto.VirtualPlacementSizeCheckDto;
import com.team.lifestyle.dto.VirtualPlacementSizeCheckRequest;
import com.team.lifestyle.service.VirtualPlacementService;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/placements")
public class VirtualPlacementController {
	
	private final VirtualPlacementService placementService;
	
	@GetMapping("/products")
    public List<VirtualPlacementOptionDto> getPlacementProducts() {
		
        return placementService.getPlacementOptions();
    }
	
	@PostMapping("/size-check")
	public VirtualPlacementSizeCheckDto  checkFurnitureSize(
			@RequestBody VirtualPlacementSizeCheckRequest request) {
		
		return placementService.checkSize(request);
	}

}
