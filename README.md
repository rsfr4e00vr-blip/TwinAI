# TwinAI — Local-first Android AI Agent

**Current development: 0.17.6 battery diagnostics reliability (Android build and device validation required)**

**Stage 13 · version 0.17.5 (voice control + owner-controlled agent + learned-data sync)**

Один установленный APK TwinAI поддерживает обе роли: телефон-Склад (Master) хранит и запускает интеллект, память, проекты и инструменты; второй телефон с тем же TwinAI (Client) подключается к нему. Отдельные приложения-компаньоны, Shizuku, ADB или PocketPal не нужны. На обоих телефонах используется одно приложение; сетевое сопряжение выполняется через встроенный экран Devices.

## Что уже есть в исходниках

| Модуль | Состояние |
|--------|-----------|
| Автовыбор ролей по устройству (Redmi 10C → Склад, OPPO Reno5 Lite/CPH2205 → Мастер) только при первом запуске; ручной выбор всегда сохраняется | Добавлено в 0.17.5; проверка на реальных устройствах нужна |\n| Jetpack Compose UI + тёмная тема + аватар + переключаемый полноэкранный режим | Реализовано в 0.12.0; CI и устройство требуют проверки |
| Диагностика устройства (батарея, RAM, температура, история) | Готово |
| Долговременная память + база знаний (txt/md/код) | Готово |
| Агент с инструментами (файлы, zip, remember, web_fetch, backup…), до 40 шагов на задачу и повторная попытка исправить ошибочный JSON | Реализовано; качество зависит от выбранной модели |
| Режим Autopilot (без подтверждения для ограниченного набора безопасных действий; файловые изменения и чувствительные действия требуют подтверждения) | Реализовано, CI проверяет |
| Twin Connect: локальный HTTP + outbound TLS cloud relay (Cloudflare Worker/DO), повторяемая синхронизация обучения Client → Warehouse | Код реализован; Worker нужно развернуть, Android CI и два телефона проверить |
| Нативный llama.cpp JNI runtime (arm64-v8a) | Добавлен в исходники; сборка проверяется CI |
| Выбор локальной GGUF-модели на Складе | Qwen2.5 0.5B и Qwen2.5-Coder 1.5B; безопасная загрузка и импорт GGUF |
| Подключение к внешнему `llama-server` | Резервный backend |
| Потоковый чат, голос (локальный STT + системный TTS), импорт документов | Исходники реализованы; проверка на устройстве нужна |
| Голосовые Android-действия: набор номера, SMS-черновик, камера, будильник, таймер, календарь, контакты, системные настройки | Добавлены системные Intent-маршруты; доступность зависит от приложений Android и подтверждения владельца |
| Запуск приложений с небольшими ошибками распознавания названия | Реализован консервативный fuzzy-поиск; неоднозначные совпадения отклоняются |
| Анализ экрана | Чтение доступного Android Accessibility-дерева и анализ текста локальной LLM; визуальное понимание произвольных изображений пока не реализовано |

**Ограничения:** автоматический Bluetooth-поиск и прямой RFCOMM-транспорт пока не реализованы. Для Bluetooth можно включить системный Bluetooth-модем (PAN): Склад показывает адреса всех активных частных IPv4-интерфейсов, включая `bnep`/Bluetooth PAN, а Клиент подключается к такому IP и порту 8765. Синхронизация заметок, навыков, документов и фактов профиля работает поверх активного канала — Wi-Fi, hotspot, Bluetooth PAN, VPN, мобильные данные либо HTTPS Cloudflare relay. Для мобильного интернета без прямого входящего IP используется развёрнутый Cloudflare relay либо VPN. Экран читается через доступные Android Accessibility-подписи и текст, а не как полноценное компьютерное зрение. GGUF-веса скачиваются отдельно на Склад; прямое локальное LAN-соединение пока остаётся HTTP. Для связи через публичный интернет используется TLS WSS/HTTPS Cloudflare relay. Голосовой wake-word работает локально через русскую Vosk-модель и ограниченную грамматику; системные ограничения Android 14+ и OEM по микрофону/фоновой службе сохраняются.

## Синхронизация обучения на Склад

Режим агента включён по умолчанию в чате, а пользовательский переключатель запоминает выбор. Когда Клиент подключён и привязан к Склада, TwinAI один раз автоматически пытается передать локальные обученные заметки, документы базы знаний, навыки и факты профиля. Вкладка Devices также содержит кнопку **«Синхронизировать обучение на Склад»** для повторного запуска. Передача выполняется последовательно через тот же авторизованный API и выбранный адрес подключения: LAN/Wi-Fi, точку доступа, Bluetooth PAN, VPN или HTTPS relay. Повторный запуск не должен создавать копии заметок и навыков: импортированные документы получают стабильное пространство имён для каждого Клиента и обновляют свою копию при изменении. Данные на Складе не удаляются. История переписки и пароли в эту синхронизацию не входят.

Агент выполняет до 40 шагов за одну задачу, а при неверном JSON-ответе модели может дважды попросить исправить формат. Это защита от зацикливания, а не обещание бесконечного или гарантированно успешного выполнения любой команды. Файловые изменения требуют отдельного подтверждения владельца даже при Autopilot.

## Голосовое управление

См. [`docs/VOICE_CONTROL.md`](docs/VOICE_CONTROL.md). Регистрация голоса владельца необязательна; при наличии профиля он используется как дополнительная проверка. Для управления экраном нужно включить службу специальных возможностей Android. Звонки и SMS открываются в системном приложении и не отправляются без отдельного подтверждения.

## Подключение через интернет и мобильную сеть

TwinAI 0.14.0 включает исходники Cloudflare Worker + Durable Object ретранслятора в `cloud-relay/`. Склад сам устанавливает исходящее WSS-соединение, поэтому не нужен белый IP, проброс портов или отдельное приложение на телефоне. Развёртывание и инструкция: [`cloud-relay/README.md`](cloud-relay/README.md). Можно развернуть вручную или запустить GitHub Actions **Deploy TwinAI Cloud Relay** после добавления двух Cloudflare secrets. Это личный relay, который владелец разворачивает в своём Cloudflare-аккаунте; он не размещён OpenAI. До успешного deploy и теста на двух телефонах функция не считается проверенной.

## Встроенная локальная модель

Во вкладке Devices на устройстве-Складе можно выбрать Qwen2.5 0.5B Instruct Q4_K_M (около 491 МБ) или Qwen2.5-Coder 1.5B Q4_K_M (около 1.12 ГБ). Обе модели имеют карточки Apache-2.0. Перед скачиванием TwinAI проверяет свободное место; файл загружается во временное хранилище и становится доступен движку после проверки статуса Android DownloadManager, размера и сигнатуры GGUF. Можно импортировать GGUF с телефона. Запуск выполняется внутри TwinAI через JNI + llama.cpp на arm64-v8a. Coder 1.5B предпочтительнее для кода, если хватает RAM.

## Быстрый старт модели

1. Установите APK на телефон-Склад (Android arm64-v8a).
2. Откройте Devices → роль «Склад».
3. Нажмите «Скачать локальную нейросеть Qwen». Дождитесь уведомления Android о завершении загрузки.
4. Нажмите «Проверить и загрузить нейросеть». Первичная загрузка модели в память может занять время.
5. Откройте Chat и отправьте сообщение.

Резервный режим через `llama-server` описан в [`docs/RUN_MODEL.md`](docs/RUN_MODEL.md).

## Сборка

Откройте проект в Android Studio с Android SDK 35, NDK 27.2.12479018 и CMake 3.22.1. Нативная сборка загружает исходники llama.cpp из закреплённого upstream tag `b4513` через CMake FetchContent, поэтому для первой сборки нужен интернет. GitHub Actions автоматически собирает debug APK при push/pull request и публикует APK как workflow artifact. В этой рабочей среде нет Android SDK/NDK и доступа к Gradle distribution, поэтому локальная APK-сборка не подтверждена; статус CI нужно смотреть после загрузки проекта на GitHub.

## Архитектура

```
TwinAI/
├── app/src/main/java/com/twinai/app/
│   ├── ui/          # Avatar, Chat, Projects, Devices
│   ├── core/
│   │   ├── ai/      # TextModel, NativeLlama (JNI), ModelDownloader, LlamaServerModel
│   │   ├── agent/   # AgentRunner, tools contracts, safety
│   │   ├── memory/  # LocalMemoryStore, KnowledgeBase, Backup
│   │   └── tools/   # list/read/write/zip/remember/web…
│   ├── connect/     # MasterServer + MasterClient
│   └── device/      # diagnostics, battery history
├── docs/            # ТЗ, статус, протокол, roadmap
├── app/src/main/cpp/ # JNI bridge + CMake FetchContent llama.cpp
├── pc_master/        # Python CLI controller
└── .github/workflows/ # Android + NDK CI build
```

## Документация

- [`docs/USER_VISION.md`](docs/USER_VISION.md) — исходное видение
- [`docs/IMPLEMENTATION_STATUS.md`](docs/IMPLEMENTATION_STATUS.md) — честный статус
- [`docs/ROADMAP.md`](docs/ROADMAP.md)
- [`docs/RUN_MODEL.md`](docs/RUN_MODEL.md)
- [`docs/MASTER_CLIENT_PROTOCOL.md`](docs/MASTER_CLIENT_PROTOCOL.md)
- [`docs/OPEN_SOURCE_STACK.md`](docs/OPEN_SOURCE_STACK.md)
- [`docs/GITHUB_RELEASE_CHECKLIST.md`](docs/GITHUB_RELEASE_CHECKLIST.md)
- [`docs/THIRD_PARTY_NOTICES.md`](docs/THIRD_PARTY_NOTICES.md)

## Принципы

- Всё хранится только на телефоне-Складе.
- Модель не притворяется, если не запущена.
- Опасные действия (запись файлов, zip, restore) требуют явного подтверждения владельца даже при Autopilot.
- Лицензии моделей и весов проверяются пользователем перед скачиванием.


## Ограничения Android

Локальный детектор «Твин» работает через Vosk с русской грамматикой, затем распознавание переключается на полный словарь. Android ограничивает запуск микрофонного foreground service и доступ к микрофону из фона, особенно на Android 14+. Телефон должен быть включён; управление при полностью выключенном телефоне невозможно. При активном сервере Warehouse удерживает частичный CPU wake lock, чтобы принимать команды с выключенным экраном; это увеличивает расход батареи.

## PC Master (Windows / Linux / macOS)
A Python 3.10+ command-line controller is included in `pc_master/`. It can pair with the Warehouse, chat, inspect history/projects, teach skills and submit tasks. It stores only the Warehouse endpoint and access token. See `pc_master/README.md`.


## TwinAI 0.7.0 — Offline voice and editable learning (historical)

This section documents the original 0.7.0 implementation. In the current 0.15.0 line, Piper/VITS Irina speech output has been removed; voice replies use the Russian voice selected in Android system settings. Voice requests can use the AgentRunner task executor, with explicit approval for actions that require it.

The development branch adds the Sherpa-ONNX Android runtime, Russian Piper/VITS Irina speech output, local Vosk grammar-constrained wake detection plus Sherpa T-one streaming Russian command recognition, a «Твин» activation gate, three-sample speaker enrollment and encrypted owner-embedding storage using Android Keystore. Models are downloaded to private app storage on first launch; microphone audio is processed locally by this voice pipeline.

Open the **Hub** tab, start TwinAI, wait for the model installation status to finish, then choose **Записать мой голос · 3 образца** and speak continuously during each four-second sample. Say «Твин, открой Telegram» in one phrase, or say «Твин» and wait for the prompt before giving the command. As soon as the wake word is heard, the buffered audio is passed to the T-one streaming Russian recognizer; the command is speaker-checked before execution.

The **Memory** tab manages notes, chat history, the permanent user profile, knowledge documents and learned skills. Each entry can be deleted individually or an entire section can be cleared. User-taught skills and imported text documents are retrieved into future answers; this is memory/skill retrieval, not fine-tuning model weights.

Accessibility controls are enabled directly in Android settings and include navigation, text/button interaction, scrolling, gestures, screen text reading, quick settings, power dialog, split-screen and media volume. Brightness and screen timeout use Android's built-in Settings API after the user grants TwinAI the Modify system settings access. TwinAI does not require Shizuku or another companion app. Android still blocks privileged operations such as force-stopping arbitrary apps, changing protected global settings, bypassing app sandboxing or controlling the device while powered off.

## TwinAI 0.8.0 — Model library

- Выбор между Qwen2.5 0.5B и Qwen2.5-Coder 1.5B.
- Безопасная staged-загрузка, проверка размера/сигнатуры GGUF и импорт локального файла.
- Проверка CI и реального устройства остаётся обязательной перед объявлением релиза полностью проверенным.
\n\n## TwinAI 0.10.0 — Built-in Android controls

- All AI inference uses models managed by TwinAI and runs inside the app; no PocketPal companion application is required.
- Android permission prompts and system settings are handled for TwinAI directly. No Shizuku or ADB companion is required.


## TwinAI 0.12.0 — usability update

- Добавлен переключатель «На весь экран» / «Обычный вид» в главной панели. Полноэкранный режим скрывает системные статус- и навигационную панели; временно показать их можно системным свайпом от края. Режим включается только по желанию пользователя и запоминается между запусками.
- Подпись главного экрана исправлена: локальная модель работает внутри TwinAI; внешний `llama-server` остаётся резервным вариантом.
- Один APK поддерживает роль Warehouse/Master и Client без установки сторонних приложений-компаньонов. Системные разрешения и включение Accessibility по-прежнему подтверждаются самим Android.
- Выбранная вкладка восстанавливается после пересоздания Activity/поворота экрана. Это исходное изменение UI; сборка CI и проверка на реальном Android-устройстве обязательны перед выпуском.


## TwinAI 0.13.0 — stability work in progress

- Native llama.cpp JNI generation now forwards completed UTF-8 text chunks to the chat callback instead of waiting for the entire response. Runtime streaming still requires CI and physical-device verification.
- Brightness and screen-timeout voice/agent controls use TwinAI's built-in Android Settings API. They require the user to grant Modify system settings. No Shizuku app or Shizuku API is used.
- System animation-scale changes and force-stopping other apps are explicitly unsupported without privileged ADB/Shizuku/root access; TwinAI reports this instead of pretending the action succeeded.
- Fixed duplicate manifest query declarations and reviewed missing Shizuku bridge references.

## TwinAI 0.17.4 — local device execution with Warehouse inference
- Paired Client uses Warehouse inference while executing phone tools and showing approvals locally on the phone that heard the voice request.
- Compound voice commands no longer get swallowed by fuzzy app-name matching; flashlight/music/Bluetooth toggles route to the agent.
- Clickable Accessibility parent resolution and more accurate failure classification.
- Relay startup is cancelled when Warehouse is stopped; the existing server watchdog remains active only while the owner keeps Warehouse running.
- VersionCode 25 / 0.17.4-voice-execution. Full Android build and physical-device verification required.

- API v3 inference request limit supports up to 128 chat messages / 200,000 characters so the 40-step agent budget does not hit an earlier message-count cap.

- Added a separate, persistent **Full Access** owner switch on both Warehouse and Client. When explicitly enabled, it skips TwinAI's per-action approval prompts for registered tools; Android permissions and protected system boundaries still apply. It is off by default.


## Android voice selection

See [docs/VOICE_SELECTION.md](docs/VOICE_SELECTION.md) for choosing installed Russian TTS voices, previewing them, and configuring additional Android voice engines.
