package com.team.lifestyle.ai;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.image.ImageModel;
import org.springframework.ai.image.ImagePrompt;
import org.springframework.ai.image.ImageResponse;
import org.springframework.ai.openai.OpenAiImageOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import com.openai.client.OpenAIClient;
import com.openai.core.MultipartField;
import com.openai.models.images.ImageEditParams;
import com.openai.models.images.ImagesResponse;
import com.team.lifestyle.dto.VirtualFittingInfoDto;
import com.team.lifestyle.dto.VirtualFittingRequest;

import lombok.RequiredArgsConstructor;

@Component
@ConditionalOnProperty(name = "app.ai.fitting.provider", havingValue = "openai")
@RequiredArgsConstructor
public class OpenAiFittingClient implements VirtualFittingClient {

	private final OpenAIClient openAIClient;

	@Value("classpath:prompts/fitting.st")
	private Resource fittingPrompt;

	@Value("${app.ai.openai.image-model}")
	private String imageModelName;

	@Value("${app.image.upload-dir}")
	private Path productImageDir;

	@Override
	public FittingResult generate(Path personImagePath, List<VirtualFittingInfoDto> items) {

		// 의류 정보 조회
		// ai 전달
		// 반환
		List<String> garmentLines = new ArrayList<>();

		for (int i = 0; i < items.size(); i++) {
		    VirtualFittingInfoDto item = items.get(i);
		    garmentLines.add("%d번 이미지 — %s".formatted(i + 2, item.getFittingSlot()));
		}

		String message = new PromptTemplate(fittingPrompt)
				.render(Map.of("garmentList", String.join("\n", garmentLines)));

		List<InputStream> images = new ArrayList<>();

		try {
			images.add(Files.newInputStream(personImagePath));

			for (VirtualFittingInfoDto item : items) {
				images.add(Files.newInputStream(loadProductImage(item.getImagePath())));
			}

			MultipartField<ImageEditParams.Image> imageField = 
						MultipartField.<ImageEditParams.Image>builder()
							.value(ImageEditParams.Image.ofInputStreams(images))
							.filename("image.png")
							.contentType("image/png")
							.build();

			ImageEditParams params = ImageEditParams.builder()
							.model(imageModelName)
							.prompt(message)
							.image(imageField)
							.n(1)
							.size("1024x1024")
							.quality(ImageEditParams.Quality.HIGH)
							.build();

			ImagesResponse response = openAIClient.images().edit(params);
			
			
			String b64 = response.data()
                    .flatMap(list -> list.stream().findFirst())
                    .flatMap(com.openai.models.images.Image::b64Json)
                    .orElseThrow(() -> new IllegalStateException("결과 이미지가 없습니다."));

			byte[] result = Base64.getDecoder().decode(b64);
			Long inputTokens = response.usage().map(u -> u.inputTokens()).orElse(null);
			Long outputTokens = response.usage().map(u -> u.outputTokens()).orElse(null);
			
            return new FittingResult(result, inputTokens, outputTokens);
            
		} catch (IOException e) {
			throw new UncheckedIOException("피팅 이미지를 읽지 못했습니다.", e);
		} finally {
			for (InputStream in : images) {
				try {
					in.close();
				} catch (IOException e) {
					
				}
			}
		}
	}

	private Path loadProductImage(String imagePath) {

		Path baseDir = productImageDir.toAbsolutePath().normalize();
		Path file = baseDir.resolve(imagePath).normalize();

		if (!file.startsWith(baseDir) || !Files.isRegularFile(file)) {
			throw new IllegalStateException("상품 이미지 파일을 찾을 수 없습니다: " + imagePath);
		}

		return file;
	}

}
