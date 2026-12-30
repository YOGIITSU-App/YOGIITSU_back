<p align="center">
  <picture>
    <!-- 다크/라이트 모드 배너를 따로 쓰고 싶으면 source 한 줄을 더 추가하세요 -->
    <img style="max-width: 1024px; width: 100%; height: auto;" alt="요기있수 배너" src="https://github.com/user-attachments/assets/5c781bcb-83db-4495-ac32-ad66e8609741" />
  </picture>
</p>

<h1 align="center">YOGIITSU · 요기있수</h1>

<p align="center"><b>📱 수원대학교 전용 스마트캠퍼스 애플리케이션</b></p>

<p align="center">
  수원대학교 학우들의 캠퍼스 생활을 더 편리하게 하기 위해 개발된 통합 플랫폼입니다.<br/>
  지도, 학식, 셔틀버스, 지름길, 공지사항 등 교내 생활 필수 기능을 한 곳에서 제공합니다.
</p>

<p align="center">
  <a href="https://github.com/YOGIITSU-App/YOGIITSU_back/releases/latest"><img alt="Release" src="https://img.shields.io/github/v/release/YOGIITSU-App/YOGIITSU_back?label=release&color=4c6ef5"/></a>
  <a href="https://github.com/YOGIITSU-App/YOGIITSU_back/actions/workflows/cicd-new.yml"><img alt="Deploy" src="https://github.com/YOGIITSU-App/YOGIITSU_back/actions/workflows/cicd-new.yml/badge.svg?branch=main"/></a>
  <img alt="Java 21" src="https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white"/>
  <img alt="Spring Boot 3.5" src="https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?logo=springboot&logoColor=white"/>
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/github/license/YOGIITSU-App/YOGIITSU_back?color=868e96"/></a>
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=com.yogiitsuapp&hl=ko" target="_blank">
    <img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="요기있수 다운로드 (Google Play)" height="60"/>
  </a>
  <a href="https://apps.apple.com/kr/app/%EC%9A%94%EA%B8%B0%EC%9E%88%EC%88%98/id6751530444" target="_blank">
    <img src="https://tools.applemediaservices.com/api/badges/download-on-the-app-store/black/ko-kr?size=250x83" alt="요기있수 다운로드 (App Store)" height="60"/>
  </a>
</p>

<p align="center">
  <a href="https://web.yogiitsu.app">🌐 웹사이트</a> ·
  <a href="https://www.youtube.com/watch?v=uGwNB6_aN9s">🎬 시연 영상</a> ·
  <a href="https://github.com/YOGIITSU-App/YOGIITSU_front">📱 프론트엔드 저장소</a>
</p>

<br/>

## 📑 목차

1. [프로젝트 소개](#-프로젝트-소개)
2. [주요 기능](#-주요-기능)
3. [아키텍처](#️-아키텍처)
4. [기술 스택](#️-기술-스택)
5. [품질 · 운영](#-품질--운영)
6. [프로젝트 구조](#-프로젝트-구조)
7. [시작하기](#-시작하기)
8. [협업 규칙](#-협업-규칙)
9. [팀원](#-팀원)
10. [프로젝트 상태 및 로드맵](#-프로젝트-상태-및-로드맵)

<br/>

## 📖 프로젝트 소개

| 항목 | 내용 |
|:--|:--|
| **프로젝트명** | 요기있수 (YOGIITSU) |
| **카테고리** | 스마트 캠퍼스 앱 |
| **목적** | 수원대학교 학우들의 교내 생활 필수 정보를 **한눈에, 한 손에** 제공 |
| **플랫폼** | Android, iOS |
| **개발 기간** | 2025.01 ~ 현재 |

### 🔔 서비스 배경

> “처음 가는 건물은 위치가 헷갈리고, 프린터기나 셔틀버스 위치를 물어보는 글이 늘 올라오고,
> 지름길이 있는 줄 모르고 멀리 돌아간 경험… 저희도 새내기 때 이런 경험을 많이 했습니다.”

수원대학교 학생들은 학교 시스템이나 지도만으로는 필요한 정보를 충분히 얻기 어려워
여전히 커뮤니티나 익명 게시판에 의존할 수밖에 없는 상황입니다.

이에 따라 학생들에게 꼭 필요한 정보를 한눈에 확인할 수 있는 스마트캠퍼스 앱 ‘요기있수’를 기획하게 되었습니다.
지도 기반으로 학내 시설, 셔틀버스, 학식, 지름길 경로 등 캠퍼스 생활 필수 기능을 제공하여
학생들의 불편을 해소하고 더 편리한 학교 생활을 지원합니다.

### 👩‍🎓 서비스 대상

| 대상 | 필요한 것 |
|:--|:--|
| 🌱 **신입생** | 건물 위치, 시설 이용, 셔틀버스 정보 |
| 🖨️ **편의시설을 빠르게 찾고 싶은 학우** | 프린터기, 카페, 편의점, 식당 등의 위치 |
| 🏃 **효율적으로 이동하고 싶은 학우** | 지름길 안내로 불필요한 이동 줄이기 |
| 📋 **통합 정보가 필요한 학우** | 학식, 셔틀버스 등 생활 정보를 한 곳에서 확인 |

<br/>

## 🚀 주요 기능

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>🏫 캠퍼스 지도 & 길찾기</h3>
      <ul>
        <li>카카오맵 + Tmap API 기반 도보 길찾기</li>
        <li>건물별·층별 편의시설 안내 (프린터, 식당, 카페, 편의점 등)</li>
        <li>지름길 경로 및 건물 별칭 검색</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>🏢 건물 안내</h3>
      <ul>
        <li>건물별 학과사무실 위치 및 전화번호 확인</li>
        <li>건물 도식도 사진 제공</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h3>🍽️ 학식 조회</h3>
      <ul>
        <li>크롤링 + DB 저장으로 자동 업데이트</li>
        <li>오늘/이번 주 학식 메뉴 확인</li>
      </ul>
    </td>
    <td valign="top">
      <h3>🚌 셔틀버스</h3>
      <ul>
        <li>수원대학교 셔틀버스 시간표 및 노선</li>
        <li>정류장별 버스 도착 예상 시간</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h3>📢 공지사항 & 문의</h3>
      <ul>
        <li>관리자 전용 공지 등록/수정/삭제</li>
        <li>공지 등록 시 푸시 알림 발송</li>
        <li>문의 작성 및 관리자 답변</li>
      </ul>
    </td>
    <td valign="top">
      <h3>👤 회원 관리</h3>
      <ul>
        <li>자체 회원가입 (이메일 인증 기반)</li>
        <li>소셜 로그인 (구글, 카카오, 애플)</li>
        <li>JWT 로그인/로그아웃</li>
        <li>이메일 변경, 비밀번호 찾기/변경</li>
      </ul>
    </td>
  </tr>
</table>

### 📖 사용법

1. 앱 설치 후 회원가입
2. 지도에서 원하는 건물/편의시설 검색
3. 오늘 학식 메뉴와 셔틀버스 시간 확인
4. 공지사항으로 필요한 정보 확인

<br/>

## 🏗️ 아키텍처

<p align="center">
  <img width="800" alt="서비스 아키텍처" src="https://github.com/user-attachments/assets/6a38383c-fcbd-4f4a-af8d-0625c570ed70" />
</p>

<details>
<summary><b>🗄️ 데이터베이스 ERD 보기</b></summary>
<br/>
<p align="center">
  <img width="100%" alt="데이터베이스 ERD" src="https://github.com/user-attachments/assets/37c88bc3-90cc-4e11-a1f4-cbbd51fe7240" />
</p>
</details>

<br/>

## 🛠️ 기술 스택

### 🖥️ Backend

<p>
  <img alt="Java" src="https://img.shields.io/badge/Java%2021-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white"/>
  <img alt="Spring Boot" src="https://img.shields.io/badge/Spring%20Boot%203.5-6DB33F?style=for-the-badge&logo=springboot&logoColor=white"/>
  <img alt="Spring Security" src="https://img.shields.io/badge/Spring%20Security-6DB33F?style=for-the-badge&logo=springsecurity&logoColor=white"/>
  <img alt="JWT" src="https://img.shields.io/badge/JWT-000000?style=for-the-badge&logo=jsonwebtokens&logoColor=white"/>
  <img alt="JPA" src="https://img.shields.io/badge/Spring%20Data%20JPA-59666C?style=for-the-badge&logo=hibernate&logoColor=white"/>
  <img alt="MySQL" src="https://img.shields.io/badge/MySQL-4479A1?style=for-the-badge&logo=mysql&logoColor=white"/>
  <img alt="Gradle" src="https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white"/>
  <img alt="Firebase" src="https://img.shields.io/badge/Firebase%20FCM-DD2C00?style=for-the-badge&logo=firebase&logoColor=white"/>
  <img alt="JUnit 5" src="https://img.shields.io/badge/JUnit%205-25A162?style=for-the-badge&logo=junit5&logoColor=white"/>
  <img alt="Swagger" src="https://img.shields.io/badge/Swagger-85EA2D?style=for-the-badge&logo=swagger&logoColor=black"/>
</p>

| 구분 | 사용 기술 |
|:--|:--|
| **언어 · 프레임워크** | Java 21, Spring Boot 3.5.16 |
| **보안** | Spring Security, JWT (액세스/리프레시 토큰), 메서드 보안(`@PreAuthorize`), 요청 횟수 제한 |
| **데이터베이스 · ORM** | MySQL, JPA |
| **캐시** | Caffeine (변경이 드문 조회 데이터) |
| **스케줄링** | Spring Scheduler + ShedLock (학식 크롤링, 만료 데이터 정리) |
| **푸시 알림** | Firebase Cloud Messaging |
| **빌드 도구** | Gradle |
| **테스트** | JUnit 5, Mockito, E2E 테스트(H2 인메모리 DB), JaCoCo 커버리지 |
| **운영** | Spring Boot Actuator 헬스체크, Discord 장애 알림 |
| **문서화** | Swagger(개발 서버), Notion |
| **외부 API** | TMap API, Kakao Map API |

### 📱 Frontend

<p>
  <img alt="React Native" src="https://img.shields.io/badge/React%20Native-20232A?style=for-the-badge&logo=react&logoColor=61DAFB"/>
  <img alt="TypeScript" src="https://img.shields.io/badge/TypeScript-3178C6?style=for-the-badge&logo=typescript&logoColor=white"/>
  <img alt="Kakao Map" src="https://img.shields.io/badge/Kakao%20Map-FFCD00?style=for-the-badge&logo=kakao&logoColor=black"/>
</p>

| 구분 | 사용 기술 |
|:--|:--|
| **프레임워크** | React Native |
| **외부 API** | Kakao Map API, TMap 보행자 경로 탐색 API |

### 🚀 배포 및 인프라

<p>
  <img alt="AWS" src="https://img.shields.io/badge/AWS-232F3E?style=for-the-badge&logo=amazonwebservices&logoColor=white"/>
  <img alt="Docker" src="https://img.shields.io/badge/Docker-2496ED?style=for-the-badge&logo=docker&logoColor=white"/>
  <img alt="Nginx" src="https://img.shields.io/badge/Nginx-009639?style=for-the-badge&logo=nginx&logoColor=white"/>
  <img alt="GitHub Actions" src="https://img.shields.io/badge/GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white"/>
  <img alt="Discord" src="https://img.shields.io/badge/Discord-5865F2?style=for-the-badge&logo=discord&logoColor=white"/>
</p>

| 구분 | 사용 기술 |
|:--|:--|
| **클라우드** | AWS — EC2(컴퓨팅), RDS(데이터베이스), S3(스토리지), CloudFront(CDN), CloudWatch(모니터링) |
| **컨테이너** | Docker, Docker Compose |
| **웹 서버** | Nginx |
| **도메인 · 인증서** | Route 53, Certbot (SSL/TLS) |
| **CI/CD** | GitHub Actions (PR 테스트·커버리지 리포트, 배포 전 테스트, 배포 후 헬스체크, 실패 시 Discord 알림) |
| **버전 관리** | Git, GitHub |

<br/>

## ✅ 품질 · 운영

| 영역 | 내용 |
|:--|:--|
| 🧪 **테스트** | 단위 테스트(Mockito), 컨트롤러 테스트(`@WebMvcTest`), 실제 흐름을 검증하는 E2E 테스트(H2 인메모리 DB) |
| 📊 **커버리지** | PR마다 JaCoCo 커버리지 리포트를 댓글로 표시, 테스트 실패 시 PR 검사 실패 처리 |
| 🚢 **배포** | `develop` → 개발 서버, `main` → 운영 서버 자동 배포. 배포 전 테스트, 배포 후 헬스체크, 같은 브랜치 배포는 순서대로 실행 |
| 🚨 **장애 알림** | 서버 오류(ERROR 로그), 배포 실패, 서버 무응답을 Discord로 알림. 같은 오류는 묶어서 전송하고 민감한 값은 가려서 전송 |
| 📅 **일일 리포트** | 매일 아침 서버 응답 상태, 인증서 만료일, 최근 배포 결과를 Discord로 요약 |
| 🔐 **보안** | 관리자 API 메서드 보안, 로그인·인증 메일 요청 횟수 제한, 비밀번호 정책, 운영 환경 API 문서 비공개 |

<br/>

## 📂 프로젝트 구조

```
src/main/java/com/YOGIITSU
├── controller     # API 엔드포인트
├── service        # 비즈니스 로직
├── repository     # 데이터 접근 (Spring Data JPA)
├── entity         # JPA 엔티티
├── dto            # 요청 / 응답 객체
├── security       # 관리자 권한 확인, 요청 횟수 제한
├── jwt            # 토큰 발급 · 검증 필터
├── scheduler      # 학식 크롤링, 만료 데이터 정리
├── alert          # 서버 오류 Discord 알림
├── exception      # 예외 및 오류 코드
├── config         # 보안, 캐시, Swagger 등 설정
└── util · enums · converter
```

<br/>

## 🏁 시작하기

```bash
# 저장소 받기
git clone https://github.com/YOGIITSU-App/YOGIITSU_back.git
cd YOGIITSU_back

# 빌드 + 전체 테스트 (테스트는 H2 인메모리 DB를 사용하므로 별도 DB가 필요 없습니다)
./gradlew build
```

서버를 직접 실행하려면 MySQL과 아래 환경 변수가 필요합니다.

<details>
<summary><b>환경 변수 목록 보기</b></summary>
<br/>

| 구분 | 환경 변수 |
|:--|:--|
| 데이터베이스 | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` |
| JWT | `JWT_SECRET`, `JWT_ACCESS_EXPIRY`, `JWT_REFRESH_EXPIRY` |
| 메일 | `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `GMAIL_APP_PASSWORD` |
| 소셜 로그인 | `GOOGLE_CLIENT_ID`, `APPLE_CLIENT_ID`, `APPLE_TEAM_ID`, `APPLE_KEY_ID`, `APPLE_PRIVATE_KEY_CONTENT`, `KAKAO_APP_ID`(선택) |
| 기타 | `CORS_ALLOWED_ORIGIN`, `SWAGGER_SERVER_URL`, `FIREBASE_SERVICE_ACCOUNT_PATH`(선택), `DISCORD_WEBHOOK_URL`(선택) |

</details>

<br/>

## 🤝 협업 규칙

### 작업 흐름

```
이슈 등록  →  브랜치 생성  →  작업 · 커밋  →  Pull Request  →  리뷰 · 테스트 통과  →  병합
```

| 브랜치 | 용도 |
|:--|:--|
| `main` | 안정화 배포 브랜치 (운영 서버) |
| `develop` | 개발 통합 브랜치 (개발 서버) |
| `타입/#이슈번호` | 작업 브랜치. 예: `feat/#338`, `fix/#332` |

- 버그·개선 제안은 Issues에 등록합니다.
- 코드 스타일 가이드를 따릅니다. (Java: Google Style)
- 테스트 코드를 함께 작성합니다.
- 리뷰어 1명 이상 승인 후 병합합니다.

<details>
<summary><b>Commit Convention 보기</b></summary>
<br/>

| Commit Type        | Description                              |
|--------------------|------------------------------------------|
| `feat`             | 새로운 기능 추가                                |
| `fix`              | 버그 수정                                    |
| `docs`             | 문서 수정                                    |
| `style`            | 코드 formatting, 세미콜론 누락, 코드 자체의 변경이 없는 경우 |
| `refactor`         | 코드 리팩토링                                  |
| `test`             | 테스트 코드, 리팩토링 테스트 코드 추가                   |
| `chore`            | 패키지 매니저 수정, 그 외 기타 수정 ex) .gitignore     |
| `design`           | CSS 등 사용자 UI 디자인 변경                      |
| `comment`          | 필요한 주석 추가 및 변경                           |
| `rename`           | 파일 또는 폴더 명을 수정하거나 옮기는 작업만인 경우            |
| `remove`           | 파일을 삭제하는 작업만 수행한 경우                      |
| `!breaking change` | 커다란 API 변경의 경우                           |
| `!hotfix`          | 급하게 치명적인 버그를 고쳐야 하는 경우                   |

</details>

<br/>

## 🧑‍🤝‍🧑 팀원

<table align="center">
  <tr>
    <th colspan="1">Frontend</th>
    <th colspan="3">Backend</th>
  </tr>
  <tr>
    <td align="center"><a href="https://github.com/jongmink0"><img src="https://github.com/jongmink0.png?size=120" width="120" alt="김종민"/></a></td>
    <td align="center"><a href="https://github.com/parksomii"><img src="https://github.com/parksomii.png?size=120" width="120" alt="박소미"/></a></td>
    <td align="center"><a href="https://github.com/gayoung228"><img src="https://github.com/gayoung228.png?size=120" width="120" alt="이가영"/></a></td>
    <td align="center"><a href="https://github.com/joyes0ng"><img src="https://github.com/joyes0ng.png?size=120" width="120" alt="조예성"/></a></td>
  </tr>
  <tr>
    <td align="center"><b>김종민</b><br/><a href="https://github.com/jongmink0">@jongmink0</a></td>
    <td align="center"><b>박소미</b><br/><a href="https://github.com/parksomii">@parksomii</a></td>
    <td align="center"><b>이가영</b><br/><a href="https://github.com/gayoung228">@gayoung228</a></td>
    <td align="center"><b>조예성</b><br/><a href="https://github.com/joyes0ng">@joyes0ng</a></td>
  </tr>
</table>

<br/>

## 📌 프로젝트 상태 및 로드맵

**현재 상태**

- ✅ Android 버전 정식 배포 (Google Play Store, 2025-08-26)
- ✅ iOS 버전 정식 배포 (App Store, 2025-10-13)

**향후 계획**

- 🚧 선택형 챗봇 — 학식·편의시설·학과 사무실·셔틀·공지를 선택지로 안내 (서버 개발 완료, 앱 화면 작업 예정)
- 🌏 다국어 지원 (영어, 중국어)

<br/>

<p align="center">
  <sub>Made with ❤️ by Team YOGIITSU · <a href="LICENSE">MIT License</a></sub>
</p>
