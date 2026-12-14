package com.team.lifestyle.controller;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.VirtualFittingRequest;
import com.team.lifestyle.dto.VirtualFittingStatusDto;
import com.team.lifestyle.service.VirtualFittingService;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/fittings")
public class VirtualFittingController {

	private final VirtualFittingService virtualFittingService;
	
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<VirtualFittingStatusDto> requestFitting(
            @AuthenticationPrincipal CustomOAuth2User user,
            @ModelAttribute VirtualFittingRequest request) {

    	//회원 이력 조회(가상 피팅 이용 수 체크용)
    	//가상 피팅 처리 시작
    	//응답 반환
    	
    	VirtualFittingStatusDto accepted = virtualFittingService.createFittingTask(user.getMemberId(), request);
    	
        return ResponseEntity.accepted().body(accepted);
    }

    @GetMapping("/{requestKey}")
    public ResponseEntity<VirtualFittingStatusDto> getFittingStatus(
            @AuthenticationPrincipal CustomOAuth2User user,
            @PathVariable("requestKey") String requestKey) {

    	//요청 조회
    	//결과 응답
    	
    	VirtualFittingStatusDto status = virtualFittingService.getStatus(user.getMemberId(), requestKey);
    	 
        return ResponseEntity.ok(status);
    }

    @GetMapping("/{requestKey}/result")
    public ResponseEntity<byte[]> getFittingResult(
            @AuthenticationPrincipal CustomOAuth2User user,
            @PathVariable("requestKey") String requestKey) {

    	byte[] image = virtualFittingService.getResult(user.getMemberId(), requestKey);

        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(image);
    }
	
}
