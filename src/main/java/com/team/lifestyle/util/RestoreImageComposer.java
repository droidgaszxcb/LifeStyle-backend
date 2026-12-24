package com.team.lifestyle.util;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

import org.springframework.stereotype.Component;

import com.team.lifestyle.ai.InpaintingClient;
import com.team.lifestyle.util.RestoreAreaCalculator.RestoreArea;

import lombok.RequiredArgsConstructor;

// 7. 복원 이미지: 6단계 복원 영역을 모델로 채운 사진 이미지를 만듬
// 결과는 원래 사진과 같은 비율, 긴 변 OUTPUT_SIZE의 JPEG data URL
// 복원 영역 밖은 원래 사진을 줄인 것, 안쪽만 채운 색 (프론트는 복원 깊이 > 0인 곳만 그리므로 밖은 거의 쓰이지 않음)
@Component
@RequiredArgsConstructor
public class RestoreImageComposer {

	private static final int DILATE_PX = 2; // 마스크 확장 (깊이 지도 픽셀). 가리던 물체 테두리 색이 섞이지 않게
	private static final int OUTPUT_SIZE = 1024; // 결과 이미지 긴 변
	private static final float JPEG_QUALITY = 0.85f;

	private final InpaintingClient inpaintingClient;

	public String compose(BufferedImage photo, RestoreArea area) {
		int mw = area.width();
		int mh = area.height();

		// 1. 마스크: 복원 깊이가 있는 곳 + 테두리 확장
		boolean[] mask = new boolean[mw * mh];
		float[] depth = area.depthMm();
		
		for (int i = 0; i < mask.length; i++) {
			mask[i] = depth[i] > 0;
		}
		
		mask = dilate(mask, mw, mh, DILATE_PX);

		// 2. 모델이 받는 크기로 줄여서 채움 (긴 변 = maxSize, 비율 유지)
		int[] inSize = fit(photo, inpaintingClient.maxSize());
		
		BufferedImage small = resize(photo, inSize[0], inSize[1]);
		BufferedImage filled = inpaintingClient.inpaint(small, sample(mask, mw, mh, inSize[0], inSize[1]));

		// 3. 결과 크기로 합성: 마스크 안쪽만 채운 색을 키워서 덮음
		int[] outSize = fit(photo, OUTPUT_SIZE);
		int ow = outSize[0];
		int oh = outSize[1];
		
		BufferedImage result = resize(photo, ow, oh);
		BufferedImage big = resize(filled, ow, oh);
		
		boolean[] outMask = sample(mask, mw, mh, ow, oh);
		
		for (int y = 0; y < oh; y++) {
			
			for (int x = 0; x < ow; x++) {
				
				if (outMask[y * ow + x]) {
					result.setRGB(x, y, big.getRGB(x, y));
				}
			}
		}

		// 4. JPEG data URL
		return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(toJpeg(result));
	}

	// 사진 비율을 유지하면서 긴 변을 size로 맞춘 가로·세로
	private int[] fit(BufferedImage photo, int size) {
		double scale = (double) size / Math.max(photo.getWidth(), photo.getHeight());
		
		return new int[] { Math.max(1, (int) Math.round(photo.getWidth() * scale)),
				Math.max(1, (int) Math.round(photo.getHeight() * scale)) };
	}

	// 마스크를 다른 크기로 옮김 (가장 가까운 칸)
	private boolean[] sample(boolean[] mask, int mw, int mh, int w, int h) {
		boolean[] out = new boolean[w * h];
		
		for (int y = 0; y < h; y++) {
			
			int my = Math.min(mh - 1, (int) ((y + 0.5) * mh / h));
			
			for (int x = 0; x < w; x++) {
				
				int mx = Math.min(mw - 1, (int) ((x + 0.5) * mw / w));
				out[y * w + x] = mask[my * mw + mx];
			}
		}
		
		return out;
	}

	// 마스크를 이웃 8칸으로 times번 넓힘
	private boolean[] dilate(boolean[] mask, int w, int h, int times) {
		boolean[] cur = mask;
		
		for (int k = 0; k < times; k++) {
			
			boolean[] next = cur.clone();
			
			for (int y = 0; y < h; y++) {
				
				for (int x = 0; x < w; x++) {
					
					if (!cur[y * w + x]) {
						continue;
					}
					
					for (int dy = -1; dy <= 1; dy++) {
						
						for (int dx = -1; dx <= 1; dx++) {
							
							int nx = x + dx;
							int ny = y + dy;
							
							if (nx >= 0 && ny >= 0 && nx < w && ny < h) {
								next[ny * w + nx] = true;
							}
						}
					}
				}
			}
			
			cur = next;
		}
		
		return cur;
	}

	// 크기 변경. 2배 이상 줄일 때는 절반씩 나눠 줄인다 (한 번에 크게 줄이면 무늬가 깨짐)
	private BufferedImage resize(BufferedImage src, int w, int h) {
		BufferedImage cur = src;
		
		while (cur.getWidth() / 2 >= w && cur.getHeight() / 2 >= h) {
			cur = draw(cur, cur.getWidth() / 2, cur.getHeight() / 2);
		}
		
		return draw(cur, w, h);
	}

	private BufferedImage draw(BufferedImage src, int w, int h) {
		BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = dst.createGraphics();
		
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(src, 0, 0, w, h, null);
		g.dispose();
		
		return dst;
	}

	private byte[] toJpeg(BufferedImage image) {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
		ImageWriteParam param = writer.getDefaultWriteParam();
		param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
		param.setCompressionQuality(JPEG_QUALITY);

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		
		try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
			writer.setOutput(ios);
			writer.write(null, new IIOImage(image, null, null), param);
		} catch (IOException e) {
			throw new UncheckedIOException("복원 이미지 JPEG 변환에 실패했습니다.", e);
		} finally {
			writer.dispose();
		}
		
		return out.toByteArray();
	}
}