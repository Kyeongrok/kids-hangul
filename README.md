# 키즈 한글

YoutubeMp3 안드로이드 앱에서 분리한 아이용 따라 쓰기 공부 앱입니다. Android 10 이상, Kotlin + Jetpack Compose.

- 한글 배우기 (가나다 따라 쓰기, 아이가 직접 넣은 낱말 쓰기 — 길게 누르면 지우기)
- 숫자 공부 (1~20 따라 쓰기, 「십이 · 열둘」 두 가지로 읽어 주기)
- 알파벳 (대문자·소문자 따라 쓰기, 영어로 읽어 주기)
- 내 레고 (플레이리스트처럼 여러 목록에 부품 모으기가 첫 화면: 이름·번호·색으로 찾기, 사진 없이 부품을 찾아 넣기, 목록의 부품으로 만들 수 있는 세트 추천과 LEGO 공식 조립 설명서 열기. 「📷 알아보기」 메뉴로 부품 하나를 찍어 무슨 부품인지, 하얀 종이에 펼쳐 찍어 어떤 부품이 몇 개인지 알아보고 목록에 담기 — 부품 인식은 [Brickognize](https://brickognize.com) 무료 API, 세트·부품 정보는 [Rebrickable](https://rebrickable.com) 공개 데이터를 앱에 넣어 씀. 세트 데이터 새로 만들기: `python tools/build_lego_sets.py`)
- 내 도면 (「내 레고 → 🏗 도면」: 컴퓨터의 [번역 연습 도우미](https://github.com/Kyeongrok/translation-exercise-helper) 「레고 추천」에서 Claude가 설계하고 「휴대폰용 도면 저장」으로 만든 `.mpd` 파일을 불러와 3D로 돌려 보고, ◀ ▶ 로 한 단계씩 따라 만들기. 부품이 파일 안에 다 들어 있어 인터넷 없이 그린다. 뷰어는 three.js — 다시 만들기: `cd tools/ldraw-viewer && npm install && npm run build`)
- 컴퓨터와 주고받기 (같은 Wi-Fi의 번역 연습 도우미 「레고 추천」에서 「📱 휴대폰 연결」을 켜면: 「🏗 도면 → 💻 컴퓨터에서 받기」로 컴퓨터의 설계를 골라 받고, 목록 화면의 「💻 컴퓨터로 보내기」로 그 목록을 컴퓨터의 「내 부품」으로 보낸다. 목록 화면의 「✨ Claude에게 부탁하기」의 「💡 추천」은 컴퓨터 없이 휴대폰의 Claude 앱을 열어 부품 목록과 부탁하는 글을 넘기고(답은 Claude 앱에 나온다), 「🏗 도면」은 「불 뿜는 공룡」처럼 적은 모델의 도면을 컴퓨터에 로그인된 Claude Code에 부탁한다. 둘 다 앱에 API 키를 넣지 않는다. 다 된 도면은 「내 도면」에 저절로 들어온다. 컴퓨터는 방송으로 찾고, 못 찾으면 주소를 적는다)

글자를 다 쓰면 소리로 읽어 주고(TTS), 뒤에서 오르골 동요가 작게 흐릅니다(♪ 단추로 끄고 켭니다).

## 빌드

```sh
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # 한글 획 따라 쓰기 테스트
```

JDK 17이 필요합니다(GraalVM의 jlink로는 빌드가 실패하니 Corretto/Temurin 등을 쓰세요).
릴리즈 서명은 환경변수 `ANDROID_KEYSTORE_FILE`, `ANDROID_KEYSTORE_PASS`(, `ANDROID_KEY_ALIAS`, 기본 `kidshangul`)로 넘깁니다.

## 릴리즈

`v1.0.0`처럼 `v`로 시작하는 태그를 올리면 GitHub Actions가 APK를 빌드해 [Releases](../../releases)에 `KidsHangul-v1.0.0.apk`로 올립니다.
`main`에 올리면 빌드·테스트만 하고 APK는 실행 결과의 아티팩트로 남깁니다.
앱은 `Kyeongrok/kids-hangul` 저장소의 최신 릴리즈를 보고 새 버전을 알려 줍니다.

```sh
git tag v1.0.0 && git push origin v1.0.0
```

폰에서 지우지 않고 업데이트하려면 저장소 Secrets에 `ANDROID_KEYSTORE_B64`(키스토어 base64), `ANDROID_KEYSTORE_PASS`, (선택) `ANDROID_KEY_ALIAS`를 넣어 늘 같은 키로 서명해야 합니다.
