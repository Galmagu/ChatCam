# 개발 가이드

작업 전 GitHub main의 최신 커밋과 AndroidManifest.xml을 확인한다. 이전 세션의 임시 작업 폴더와 서명 키가 다음 세션에도 남아 있다고 가정하지 않는다.

## 코드 위치

| 파일 | 역할 |
|---|---|
| [Main.java](../src/Main.java) | 화면, 터치와 줌, 명령 분기, HDR 설정 저장, 호환 카메라, JPEG 회전·합성·갤러리 저장 |
| [Korean.java](../src/Korean.java) | 한국어 수치·상대 명령과 후속 조절 |
| [Analyzer.java](../src/Analyzer.java), [Scene.java](../src/Scene.java) | 미리보기 표본, RGB 히스토그램, 암부와 번짐 추정, 연속 보정 |
| [Subject.java](../src/Subject.java), [Looks.java](../src/Looks.java) | 촬영 모드, EV 편향, 스타일, 강도 |
| [Preview.java](../src/Preview.java), [Grade.java](../src/Grade.java) | GPU 미리보기와 CPU 사진 보정. 색감 공식을 바꿀 때 두 경로를 비교한다 |
| [ReferenceLook.java](../src/ReferenceLook.java) | 기준 사진과 카메라 미리보기의 통계를 비교해 기존 색감 슬라이더 값으로 변환 |
| [CameraEngine.java](../src/CameraEngine.java) | Camera2, 렌즈, 초점, 수동 센서 요청, JPEG 수신, 미리보기 복원 |
| [CameraChoices.java](../src/CameraChoices.java), [Capture.java](../src/Capture.java) | 카메라 설정 선택과 해상도 평가 |
| [Bracket.java](../src/Bracket.java), [Hdr.java](../src/Hdr.java) | 자동 노출 계획, 수동 명령 검증, 촬영 순서 변환과 혼합 강도 |
| [Fusion.java](../src/Fusion.java) | 평행 이동 정렬, 움직임 추정, 마스크 보간, 밝기별 혼합 |
| [Diagnostics.java](../src/Diagnostics.java) | 같은 버전 최근 200줄, 미리보기 FPS, CPU, 메모리, 배터리 온도, 열 상태 |

보정 배열은 색온도, 틴트, 채도, 대비, 하이라이트, 그림자, 블랙 레벨, 선명도, 그레인, 비네팅 순이다. 네온은 수동 센서 지원 시 4장, 미지원 시 조건에 따라 자동 노출 3장 또는 단일 촬영이다. 야경은 같은 노출 3장, 술병은 반사광이 강할 때 3장을 시도한다. 호환 카메라는 단일 촬영이다.

## 테스트

저장소 루트에서 JDK 17과 Bash로 실행한다. 테스트는 순수 Java 로직을 검증한다. 실기기 카메라, 터치, 저장 결과는 [별도로 확인](HDR.md)한다.

```bash
set -eu
classes=$(mktemp -d)
javac --release 8 -encoding UTF-8 -d "$classes" \
  src/{Hdr,Bracket,Fusion,Korean,Grade,Scene,Capture,CameraChoices,Looks,Subject,ReferenceLook}.java tests/*.java
for suite in HdrTest FusionTest SubjectTest LooksTest SceneTest CameraChoicesTest Commands Sizes ReferenceLookTest; do
  java -cp "$classes" "studio.chatcam.local.$suite"
done
```

## APK 빌드와 업데이트

Gradle 없이 [build.sh](../build.sh)를 사용한다. JDK 17, Android SDK Platform 35, Build Tools 35.0.0, zip이 필요하다. ANDROID_HOME은 SDK 설치 경로로 지정한다. minSdk 29, targetSdk 35다.

```bash
set -eu
bash build.sh
tools="$ANDROID_HOME/build-tools/35.0.0"
"$tools/apksigner" verify --print-certs out/ChatCam.apk
"$tools/aapt" dump badging out/ChatCam.apk | head -5
```

- 빌드할 때 out 디렉터리가 다시 만들어진다. 기존 설치본 업데이트용으로는 저장소 루트에 기존 서명 키 local.jks가 필요하다. 키가 없으면 스크립트가 임시 키를 생성한다. 임시 키로 만든 APK는 기존 설치본에 덮어쓸 수 없다.
- 0.5.6 전달본의 인증서 SHA-256은 `1dbda2d0d8de60b178aab1b41bfe32d79109d13b00a75e6c4318cb6ee7be5821`이다. 업데이트 전달 전에 패키지 studio.chatcam.local과 인증서 일치를 확인한다. 키가 없으면 업데이트 호환 여부를 알리고 기존 앱과 설정을 보존한다.
- [GitHub Actions](../.github/workflows/android.yml)는 push 또는 수동 실행에서 APK를 빌드한다. 현재 JVM 테스트는 별도로 실행해야 한다. Actions 산출물은 기존 설치본과 서명이 다를 수 있다.
- 릴리스 시 AndroidManifest.xml의 versionCode를 증가시키고 versionName을 갱신한다. 테스트와 서명 확인 후 버전명을 붙인 APK를 전달하고 GitHub에는 변경된 소스, 테스트, 문서만 올린다. 키, out 디렉터리, 개인 촬영물과 진단 로그는 커밋하지 않는다.
