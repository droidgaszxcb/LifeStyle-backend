package com.team.lifestyle.rag.vector;

// alreadySaved: 벡터가 이미 최신이라 완료로 적은 수, queued: 새로 임베딩하려고 대기에 넣은 수
public record VectorBulkResponse(int alreadySaved, int queued) {
}
