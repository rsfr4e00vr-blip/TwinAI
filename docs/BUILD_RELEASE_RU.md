# Сборка TwinAI VIP и получение файлов

Эта инструкция относится к ветке `feat/voice-screen-recording` и PR #27.

## Что создаётся

- `TwinAI_VIP.zip` — полный архив исходного проекта, включая Android-код, native C++/CMake, ресурсы, документацию и GitHub Actions workflows.
- `TwinAI-debug-apk` — устанавливаемый debug APK после успешного Gradle/NDK build.
- `TwinAI Android emulator smoke test` — отчёт инструментального smoke test на Android emulator.

## Как получить ZIP

1. Открой репозиторий TwinAI на GitHub и выбери вкладку **Actions**.
2. Открой workflow **Package TwinAI VIP source**.
3. Нажми **Run workflow**, выбери ветку `feat/voice-screen-recording` и подтверди запуск.
4. Дождись статуса **Success**.
5. Открой завершённый запуск и скачай artifact **TwinAI_VIP-source**. Внутри находится `TwinAI_VIP.zip`.
6. После скачивания распакуй ZIP в отдельную папку. Не загружай содержимое поверх старого проекта без резервной копии.

Workflow сам выполняет `git archive`, проверяет ZIP через `unzip -t` и публикует artifact на 30 дней.

## Как получить APK

1. В **Actions** открой workflow **Build TwinAI Android APK**.
2. Запусти его для ветки `feat/voice-screen-recording`.
3. Дождись успешного выполнения unit tests и `:app:assembleDebug`.
4. Скачай artifact **TwinAI-debug-apk** из успешного запуска.
5. Устанавливай APK только после успешной сборки; debug APK не является подписанным production-релизом.

## Если запуск не получает runner

Если GitHub показывает ошибку до шага Checkout и у job нет runner/steps, сборка не начиналась. Это не результат Kotlin-компиляции и не означает, что тесты прошли или упали. Проверь, что Actions разрешены для репозитория и что GitHub-hosted runners доступны аккаунту; затем повтори запуск. Пока runner не назначен, ZIP/APK artifacts не создаются.

## Текущие ограничения релиза

- Android MediaProjection требует системного подтверждения владельца для каждой сессии записи.
- Запись сохраняет экран и звук микрофона/окружения; внутренний звук других приложений пока не записывается.
- Локальный Master/Client HTTP передаёт bearer token без TLS; использовать только в доверенной локальной сети.
- Реальное устройство и батарейное поведение должны быть проверены отдельно.
