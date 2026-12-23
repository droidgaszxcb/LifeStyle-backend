package com.team.lifestyle.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ProductQueryRepositoryKeywordTest {

    @Test
    @DisplayName("한 단어는 그대로다")
    void singleWord() {
        assertEquals(List.of("가을"), ProductQueryRepository.splitKeyword("가을"));
    }

    @Test
    @DisplayName("띄어쓰기로 나누고, 여러 칸·전각 공백·중복 단어는 정리한다")
    void splitsBySpace() {
        assertEquals(List.of("가을", "셔츠"), ProductQueryRepository.splitKeyword("가을 셔츠"));
        assertEquals(List.of("가을", "셔츠"), ProductQueryRepository.splitKeyword("  가을 \t\u3000 셔츠  가을 "));
    }

    @Test
    @DisplayName("#은 떼고, 붙여 쓴 태그도 나눈다")
    void removesHash() {
        assertEquals(List.of("가을"), ProductQueryRepository.splitKeyword("#가을"));
        assertEquals(List.of("가을", "셔츠"), ProductQueryRepository.splitKeyword("#가을 셔츠"));
        assertEquals(List.of("가을", "레귤러핏"), ProductQueryRepository.splitKeyword("#가을#레귤러핏"));
    }

    @Test
    @DisplayName("#만 넣으면 전체 상품이 나오지 않게 #을 그대로 찾는다")
    void onlyHash() {
        assertEquals(List.of("#"), ProductQueryRepository.splitKeyword("#"));
    }

    @Test
    @DisplayName("단어는 앞에서부터 10개까지만 쓴다")
    void limitsWords() {
        String keyword = IntStream.rangeClosed(1, 50).mapToObj(i -> "단어" + i).collect(Collectors.joining(" "));

        List<String> words = ProductQueryRepository.splitKeyword(keyword);

        assertEquals(10, words.size());
        assertEquals("단어1", words.get(0));
        assertEquals("단어10", words.get(9));
    }
}
