# TwinAI roadmap

## Foundation → Stage 4 (текущий архив)

Compose UI, диагностика, батарея, память, знания, агент с инструментами, Twin Connect (HTTP), подключение к llama-server, аватар, голос.

## Stage 5 — Local AI runtime (следующий большой шаг)

- Оценка Llamatik / JNI-обёртки llama.cpp
- Нативная загрузка GGUF внутри приложения (без Termux)
- Управление моделями: скачивание, проверка RAM, переключение
- Потоковая генерация и отмена

## Stage 6 — Memory & knowledge

- Векторный поиск / простой локальный RAG
- Импорт PDF (text extraction)
- Контроль срока хранения и удаление

## Stage 7 — AI coding workspace

- Diff + approval UI
- Адаптеры build/test (где возможно на Android)
- Улучшенный planner и retry

## Stage 8 — Twin Connect hardening

- TLS / mTLS или WebSocket + шифрование
- QR-pairing
- Отзыв устройств, rate limits

## Stage 9 — Autopilot & polish

- Многошаговые сценарии с чекпоинтами
- Голосовой диалог hands-free
- Low-power / reduced-motion
- Backup/restore всего Склада
- Сборка release APK + тесты на устройствах
