package com.team.lifestyle.controller;

import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.WebUtils;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.VirtualPlacementOptionDto;
import com.team.lifestyle.dto.VirtualPlacementRequest;
import com.team.lifestyle.dto.VirtualPlacementSizeCheckDto;
import com.team.lifestyle.dto.VirtualPlacementSizeCheckRequest;
import com.team.lifestyle.dto.VirtualPlacementStatusDto;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.VirtualPlacementService;

import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/placements")
public class VirtualPlacementController {
	
	private static final String VIRTUAL_REQUESTING = "VIRTUAL_REQUESTING";
	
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
	
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<VirtualPlacementStatusDto> requestPlacement(
			@AuthenticationPrincipal CustomOAuth2User user,
			@ModelAttribute VirtualPlacementRequest request,
			HttpSession session) {

		synchronized (WebUtils.getSessionMutex(session)) {
			
			if (session.getAttribute(VIRTUAL_REQUESTING) != null) {
				throw new BusinessException(ErrorCode.AI_REQUEST_IN_PROGRESS);
			}
			
			session.setAttribute(VIRTUAL_REQUESTING, true);
		}
		
		try {
			return ResponseEntity.accepted().body(placementService.createPlacementTask(user.getMemberId(), request));
		} finally {
			session.removeAttribute(VIRTUAL_REQUESTING);
		}
	}
	
	@GetMapping("/{requestKey}")
	public VirtualPlacementStatusDto getPlacementStatus(
			@AuthenticationPrincipal CustomOAuth2User user,
			@PathVariable("requestKey") String requestKey) {
		
		return placementService.getStatus(user.getMemberId(), requestKey);
	}

	@GetMapping(value = "/{requestKey}/result", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<byte[]> getPlacementResult(
			@AuthenticationPrincipal CustomOAuth2User user,
			@PathVariable("requestKey") String requestKey) {
		
		return ResponseEntity.ok()
				.contentType(MediaType.APPLICATION_JSON)
				.body(placementService.getResult(user.getMemberId(), requestKey));
	}
	
	// 방 메시 GLB (결과 JSON의 roomUrl). 한 번 받으면 서버에서 삭제되고 다시 요청하면 410
	@GetMapping("/{requestKey}/room")
	public ResponseEntity<byte[]> getPlacementRoom(
			@AuthenticationPrincipal CustomOAuth2User user,
			@PathVariable("requestKey") String requestKey) {
		
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType("model/gltf-binary"))
				.cacheControl(CacheControl.noStore())
				.body(placementService.getRoom(user.getMemberId(), requestKey));
	}
}
