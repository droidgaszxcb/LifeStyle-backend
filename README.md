# FORM & ROOM

남성 의류와 가구를 함께 파는 AI 라이프스타일 쇼핑몰입니다. 문장으로 상품을 찾고, 옷을 입어 보고, 내 방에 가구를 놓아 볼 수 있습니다.

![메인 화면](docs/images/main.jpg)

- **프론트엔드 저장소:** [LifeStyle-frontend](https://github.com/hyeongjun123/LifeStyle-frontend)
- **개발 기간:** 2026.12 (3주)

## 주요 기능

| 기능 | 내용 |
|---|---|
| **AI 상품 검색** | "둘이 앉아서 영화 보기 좋은 소파"처럼 문장으로 물으면 알맞은 상품을 골라 이유와 함께 추천 |
| **AI 가상 피팅** | 내 사진에 고른 옷을 입힌 이미지 생성 |
| **AI 가구 배치** | 방 사진의 깊이와 바닥을 분석해 3D 가구를 배치하고, 방 크기와 가구 규격 비교 |
| **쇼핑** | 상품 검색과 필터, 찜, 장바구니, 주문, 모의 결제, 리뷰 |
| **회원** | 구글, 카카오 소셜 로그인, 배송지, 주문 내역 관리 |
| **관리자** | 통계 대시보드, 상품, 재고, 주문, 회원, 태그, AI 데이터 관리 |

![상품 목록](docs/images/products.jpg)

## 시스템 구성

```mermaid
flowchart LR
    W["프론트엔드<br/>React, Vite"] -->|"/api"| S["백엔드<br/>Spring Boot"]
    S --> D[("PostgreSQL<br/>+ pgvector")]
    S -->|"AI 상품 검색"| G["Gemini"]
    S -->|"가상 피팅"| O["OpenAI"]
    S -->|"3D 방 만들기"| P["Python AI 서버"]
    S -->|"소셜 로그인"| L["구글, 카카오"]
```

## AI 상품 검색 (RAG)

```mermaid
flowchart TD
    Q["손님 질문"] --> A["LLM 1: 질문 분석"]
    A -->|"안 파는 상품"| N["안내 메시지"]
    A -->|"검색어, 분류, 가격"| V["벡터 검색 (pgvector)"]
    V --> D["가격, 판매 상태 확인 (PostgreSQL)"]
    D -->|"후보 최대 20개"| S["LLM 2: 상품 고르기<br/>추천 이유 작성"]
    S --> C["후보에 없는 상품 번호 제거"]
    C --> R["추천 결과"]
```

가격처럼 정확해야 하는 조건은 DB와 코드로 거르고, 뜻을 이해해야 하는 일은 LLM에 맡겼습니다.

| 항목 | 벡터 검색만 | 개선 후 |
|---|---|---|
| 추천 정확도 | 70.4% | **98.2%** |
| 가격이 든 질문의 정확도 | 39.3% | **95.0%** |
| 맞는 상품을 찾은 질문 | 88개 중 71개 | **88개 중 81개** |
| 답이 없는 질문 거르기 | 12개 중 7개 | **12개 중 12개** |

상품 483개에 같은 질문 100개를 두 방식으로 검색해 비교한 결과입니다(2026-12-23). 정답 기준은 결과를 보기 전에 정했고, 채점은 코드와 AI로 했습니다. 평가에는 H&M Personalized Fashion Recommendations(Kaggle)와 Amazon Berkeley Objects(CC BY 4.0) 데이터를 썼습니다.

## 기술 스택

| 구분 | 기술 |
|---|---|
| 백엔드 | Java 21, Spring Boot 4.2, Spring Security(OAuth2), Spring Data JPA, QueryDSL |
| AI | Spring AI 2.1, Gemini(`gemini-embedding-001`, `gemini-3.5-flash-lite`), OpenAI, ONNX Runtime |
| 데이터베이스 | PostgreSQL 16, pgvector |
| 프론트엔드 | React 19, Vite, Three.js |
| 배포 | Docker, Docker Compose, AWS |
| 문서와 테스트 | Swagger(springdoc), JUnit 5 |

## 실행 방법

JDK 21과 Docker Desktop이 필요합니다.

**1. 저장소 두 개 받기**

```powershell
git clone -b devlop https://github.com/droidgaszxcb/LifeStyle-backend.git
git clone -b develop https://github.com/hyeongjun123/LifeStyle-frontend.git
```

**2. 환경 변수 넣기**

`LifeStyle-backend/.env.example`을 `.env`로 복사하고 값을 채웁니다. AI 키는 아무 글자나 넣어도 서버는 켜지고, 그 키를 쓰는 기능만 안 됩니다. 소셜 로그인을 쓰려면 아래 값도 추가합니다.

```text
GOOGLE_CLIENT_ID=
GOOGLE_PASSWORD=
KAKAO_CLIENT_ID=
KAKAO_CLIENT_SECRET=
```

**3. DB 켜고 데이터 넣기** (빈 DB에서 처음 한 번만)

```powershell
docker compose -f LifeStyle-backend/compose.yaml --env-file LifeStyle-backend/.env up -d --wait
docker cp LifeStyle-frontend/database/. lifestyle-local-pgvector-1:/tmp/database
docker exec lifestyle-local-pgvector-1 psql -U lifestyle_vector -d lifestyle_vector -v ON_ERROR_STOP=1 -q -f /tmp/database/schema.sql
docker exec lifestyle-local-pgvector-1 psql -U lifestyle_vector -d lifestyle_vector -v ON_ERROR_STOP=1 -q -f /tmp/database/dummy/dummy.sql
docker exec lifestyle-local-pgvector-1 psql -U lifestyle_vector -d lifestyle_vector -v ON_ERROR_STOP=1 -q -f /tmp/database/dummy/seed_reviews.sql
```

**4. 백엔드 켜기**

```powershell
cd LifeStyle-backend
.\gradlew.bat bootRun --args='--spring.profiles.active=local'
```

API 문서는 http://localhost:8080/swagger-ui.html 에서 볼 수 있습니다.

**5. 프론트엔드 켜기** (새 터미널, Node.js 22.12 이상)

```powershell
cd LifeStyle-frontend
npm.cmd ci
npm.cmd run dev
```

브라우저에서 http://localhost:5173 을 엽니다. AI 상품 검색을 쓰려면 관리자 화면의 "AI 데이터"에서 전체 상품을 한 번 임베딩해야 합니다.

## 폴더 구조

```text
src/main/java/com/team/lifestyle
├─ controller, service, repository   쇼핑몰, 회원, 관리자, 가상 피팅, 가구 배치
├─ entity, dto, enums                테이블, 요청과 응답, 코드 값
├─ rag
│  ├─ recommend                      질문 분석, 벡터 검색, 상품 고르기
│  └─ vector                         상품 임베딩, 벡터 갱신
├─ ai                                가상 피팅, 깊이 추정, 3D 방 만들기 호출
├─ config, exception, util           설정, 공통 오류 처리, 공통 기능
deploy                               배포용 Docker Compose
```

## 팀원

| 이름 | 맡은 일 |
|---|---|
| [ikseong01](https://github.com/ikseong01) | 백엔드: 회원, 상품, 주문, 리뷰, 관리자 |
| [droidgaszxcb](https://github.com/droidgaszxcb) | AI: 가상 피팅, 가구 배치, 배포 |
| [Fwe1](https://github.com/Fwe1) | RAG: AI 상품 검색, 상품 데이터 |
| [hyeongjun123](https://github.com/hyeongjun123)     | 프론트엔드: 전체 화면                       |
| [googi7979-glitch](https://github.com/googi7979-glitch) | 프론트엔드: 주문, 배송지, 구매 흐름 테스트  |
