# TinyASR Dictation для Android

Афлайн-дыктовка для ARM64-смартфонаў на Android 8.0+ без root, рэгістрацыі, рэкламы і хмарных API. Інтэрфейс і выбар мовы маўлення: беларуская, руская і англійская.

Распазнаванне выконвае арыгінальны [TinyASR](https://github.com/dkaraush/tinyasr), а не іншы ASR-рухавік. Зафіксаваны коміт рухавіку: `39021c5372df3d311c9968583c60331e03ab097b`.

## Магчымасці

- запіс з мікрафона праз Android `AudioRecord` у mono PCM16, 16 kHz;
- распазнаванне выбраных аўдыяфайлаў з афлайн-дэкадаваннем праз `MediaExtractor`/`MediaCodec` і канверсіяй у mono PCM16, 16 kHz;
- поўнакантэкстнае распазнаванне пасля спынення запісу або апрацоўкі аўдыяфайла;
- асобныя мадэлі для беларускай мовы і сумесная мадэль для рускай і англійскай;
- рэдагаваны вынік з лічыльнікам слоў і сімвалаў; дзеянні «Рэдагаваць», «Капіяваць», «Падзяліцца» і «Выдаліць» (у дадатковым меню), Snackbar пасля капіявання;
- вялікая круглая кнопка мікрафона са станамі: гатовы, запіс (таймер і пульсацыя), апрацоўка, памылка з паўторам;
- светлая і цёмная тэмы Material 3 з мякка-фіялетавым акцэнтам, кампактная картка выбару мовы з Bottom Sheet;
- асноўны экран без агульнай пракруткі: уся кампазіцыя змяшчаецца на экране, доўгі тэкст пракручваецца толькі ўнутры поля рэдагавання;
- лакалізаваны інтэрфейс BE / RU / EN;
- толькі ABI `arm64-v8a`, `minSdk 26`;
- адсутнасць дазволу `android.permission.INTERNET` у маніфесце.

Аўтаматычнае вызначэнне мовы і live-распазнаванне пакуль не рэалізаваны: мову трэба абраць перад запісам або імпартам аўдыяфайла, а тэкст з’яўляецца пасля апрацоўкі.

## Архітэктура

```text
Kotlin UI
   │
   ├── AudioRecord → часовы PCM16-файл у cacheDir
   ├── Аўдыяфайл → MediaExtractor/MediaCodec → PCM16 у cacheDir
   │                 └── PcmFileConverter → mono, 16 kHz
   │
   └── TinyAsrEngine → JNI (C++) → Rust C ABI
                            │
                            ├── чытанне PCM блокамі па 16 KiB
                            ├── TinyASR Models::load_file
                            ├── TinyASR Transcription::push / next / finish
                            └── складанне слоў з улікам join
```

- `app/src/main/java/by/tinyasr/dictation/` — UI, дазволы, запіс, імпарт аўдыя і кіраванне мадэлямі.
- `native/bridge/src/lib.rs` — уласны Rust-мост непасрэдна да API TinyASR.
- `app/src/main/cpp/tinyasr_jni.cpp` — тонкі JNI-адаптар.
- `native/tinyasr/` — афіцыйны рухавік, які загружае `scripts/fetch-tinyasr.sh`; каталог не захоўваецца ў git.
- `app/src/main/assets/models/` — мадэлі, якія загружае `scripts/download-models.sh`; файлы не захоўваюцца ў git.

Перад першым распазнаваннем мадэлі капіруюцца з APK у прыватны `filesDir/models`, каб Rust мог адкрыць іх як звычайныя файлы. Часовыя PCM-файлы выдаляюцца пасля апрацоўкі. Праграма не адпраўляе аўдыё або тэкст на сервер. Дзеянні «Падзяліцца» і «Капіяваць» выконваюцца толькі па жаданні карыстальніка.

## Патрабаванні для зборкі

Рэкамендаваны Linux або WSL2:

- JDK 17;
- Android Studio з Android SDK 35;
- Android NDK `26.1.10909125`;
- CMake `3.22.1` праз SDK Manager;
- Rust 1.85+ і `rustup`;
- `git`, `curl`, `gzip`, `sha256sum`.

Дадаць Rust-цэль:

```bash
rustup target add aarch64-linux-android
```

## Загрузка рухавіку і мадэляў

З кораня праекта:

```bash
./scripts/fetch-tinyasr.sh
./scripts/download-models.sh
```

Першы скрыпт робіць sparse-checkout толькі зыходнікаў TinyASR і зафіксаванага коміту. Другі загружае з афіцыйнага сховішча і правярае SHA-256:

- `be.tzf` — беларуская мова;
- `en-ru-uk.tzf` — руская і англійская мовы;
- `silero_vad.onnx` — вызначэнне маўлення.

Распакаваныя мадэлі займаюць каля 82 MB. Яны ўключаюцца ў APK, таму выніковы файл вялікі. Афіцыйныя мадэлі таксама апублікаваны на [Hugging Face](https://huggingface.co/TelegramMessenger/TinyASR).

## Зборка APK

Задайце шлях да NDK для асобнага запуску native-скрыпта:

```bash
export ANDROID_NDK_HOME="$HOME/Android/Sdk/ndk/26.1.10909125"
./scripts/build-tinyasr-android.sh
```

Забраць увесь APK:

```bash
./gradlew assembleDebug
```

Gradle сам перадае `android.ndkDirectory` у `build-tinyasr-android.sh`, таму пры зборцы праз Gradle асобны экспарт не абавязковы. Задача `preBuild` выконвае cargo для `aarch64-linux-android`, пасля чаго CMake лінкуе Rust static library з JNI.

Вынік:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Для Android Studio адкрыйце корань праекта, дачакайцеся Gradle Sync і запусціце `app` на рэальным ARM64-смартфоне. Перад зборкай абавязкова выканайце `download-models.sh`.

## Праверкі

Host-тэсты Rust-моста не патрабуюць Android SDK:

```bash
./scripts/test-rust.sh
```

Kotlin-тэсты, Android Lint і поўная зборка:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Smoke-тэст з рэальнымі мадэлямі і ўсімі трыма мовамі на host:

```bash
TINYASR_TEST_MODEL_DIR="$PWD/app/src/main/assets/models" \
    cargo test --manifest-path native/bridge/Cargo.toml \
    real_models_transcribe_silence -- --ignored
```

Зборка і праца на канкрэтным смартфоне павінны быць правераны асобна. Гэты рэпазіторый змяшчае зыходны праект, а не загадзя падпісаны і правераны на ўсіх прыладах APK.

## Ліцэнзія

Праект і TinyASR распаўсюджваюцца на ўмовах **GPL-3.0-or-later**; тэкст знаходзіцца ў `LICENSE`. Мадэлі TinyASR таксама распаўсюджваюцца на ўмовах GPL-3.0-or-later. Пры распаўсюджванні APK трэба выконваць GPL, уключаючы прадастаўленне адпаведнага зыходнага кода, паведамленняў аб ліцэнзіі і права карыстальніка мадыфікаваць і перазбіраць праграму. Гл. `NOTICE.md` і ўмовы афіцыйнага праекта.
