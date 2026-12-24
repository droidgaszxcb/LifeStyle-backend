package com.team.lifestyle.rag.vector;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@Disabled("내 컴퓨터의 DB와 Gemini가 있어야 함. 돌릴 때만 이 줄을 주석 처리")
@SpringBootTest
@ActiveProfiles("local")
class ProductDocumentServiceTest {

    @Autowired
    private ProductDocumentService pds;
    @Autowired
    private ProductEmbeddingService pes;

    @Test
    void toTextTest() {
        System.out.println(pds.toDocument(1001L));
        System.out.println(pds.toDocument(1338L));

    }

    @Test
    void embedTest() {
        pes.embed(1001L);
    }
}
