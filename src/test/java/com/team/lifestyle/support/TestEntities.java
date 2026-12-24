package com.team.lifestyle.support;

import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

// 테스트용 Entity 만들기. Entity에는 setter가 없어서 필드 이름으로 값을 넣는다
// 예: TestEntities.create(CategoryEntity.class, "categoryId", 1L, "categoryName", "의류")
public final class TestEntities {

    private TestEntities() {
    }

    public static <T> T create(Class<T> type, Object... nameValuePairs) {
        T entity = BeanUtils.instantiateClass(type);
        for (int i = 0; i < nameValuePairs.length; i += 2) {
            ReflectionTestUtils.setField(entity, (String) nameValuePairs[i], nameValuePairs[i + 1]);
        }
        return entity;
    }
}
