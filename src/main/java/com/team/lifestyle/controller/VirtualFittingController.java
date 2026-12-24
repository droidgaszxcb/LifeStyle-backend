package com.team.lifestyle.controller;

import java.util.List;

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
import org.springframework.web.util.WebUtils;

import com.team.lifestyle.dto.CustomOAuth2User;
import com.team.lifestyle.dto.FittingProductDto;
import com.team.lifestyle.dto.VirtualFittingRequest;
import com.team.lifestyle.dto.VirtualFittingStatusDto;
import com.team.lifestyle.enums.AiUsageStatus;
import com.team.lifestyle.exception.BusinessException;
import com.team.lifestyle.exception.ErrorCode;
import com.team.lifestyle.service.VirtualFittingService;

import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/fittings")
public class VirtualFittingController {

	private static final String VIRTUAL_REQUESTING = "VIRTUAL_REQUESTING";
	
	private final VirtualFittingService virtualFittingService;
	
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<VirtualFittingStatusDto> requestFitting(
            @AuthenticationPrincipal CustomOAuth2User user,
            @ModelAttribute VirtualFittingRequest request,
            HttpSession session
    		) {

    	//회원 이력 조회(가상 피팅 이용 수 체크용)
    	//가상 피팅 처리 시작
    	//응답 반환
    	
    	//세션 잠금 처리
    	synchronized (WebUtils.getSessionMutex(session)) {
    		
            if (session.getAttribute(VIRTUAL_REQUESTING) != null) {
                throw new BusinessException(ErrorCode.AI_REQUEST_IN_PROGRESS);
            }
            
            session.setAttribute(VIRTUAL_REQUESTING, true);
        }
    	
    	try {
    		VirtualFittingStatusDto accepted = virtualFittingService.createFittingTask(user.getMemberId(), request);
    	
    		return ResponseEntity.accepted().body(accepted);
    	} finally {
    		//세션 잠금 해제
            session.removeAttribute(VIRTUAL_REQUESTING);
        }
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
	
    @GetMapping("/products")
    public List<FittingProductDto> getFittingProducts() {
    	
    	return virtualFittingService.getFittingProducts();
    }
}
