# TwinAI — масштабный аудит и hardening (кандидат 0.18.0)

Дата актуализации: 2026-11-29  
База сравнения: `main`  
Рабочая ветка: `feat/voice-screen-recording`  
Pull request: #27

> Это отчёт о проверке исходников и внесённых изменениях. Он не является сертификатом безопасности или доказательством успешной Android-сборки. CI сейчас не получил runner, поэтому Kotlin/NDK и реальные сценарии не исполнены.

## 1. Объём

Проверены основные части репозитория: Compose UI, AgentRunner и ApprovalGate, реестр инструментов, файловые операции, память и навыки, локальный llama.cpp runtime, голосовой сервис, Accessibility bridge, запись экрана, Master/Client транспорт, Cloudflare relay, Android manifest, unit/instrumentation tests и GitHub Actions.

В PR #27 относительно main — 41 изменённый файл; ветка также включает историю предыдущих этапов разработки. Эта цифра относится к ветке PR целиком, а не только к последнему hardening-пакету.

## 2. Что усилено в этом обновлении

### Agent и web-доступ
- Добавлена отдельная политика проверки URL перед загрузкой страниц.
- Разрешены только HTTP(S); отклоняются URL с userinfo, IP-литералы, localhost, локальные/зарезервированные домены и DNS-ответы с частными/служебными адресами.
- Для фактического socket route используется собственный OkHttp DNS resolver: проверяется именно список IP, который затем использует клиент для прямого соединения. Системный proxy отключён, чтобы прокси не обходил проверку адреса назначения.
- Автоматические redirects выключены; каждый redirect разбирается и проверяется вручную до следующего запроса.
- Расширена фильтрация IPv4/IPv6, включая IPv4-mapped IPv6, documentation и transition ranges.
- Ограничены типы контента, тайм-ауты и объём чтения ответа (до 300 КБ); response закрывается в `finally`.
- Сохранён owner approval для `web_fetch`.
- Добавлены 10 регрессионных тестов URL/DNS-политики, включая изменение DNS-ответа между первоначальной проверкой и socket route.

### Файлы и архивы
- `read_file` читает не более 1 МБ и отклоняет более крупные файлы до полной загрузки в память.
- ZIP экспорт ограничен 1000 файлами и 100 МБ исходных данных.
- ZIP создаётся во временный файл и только после успешного завершения переносится в целевой путь.
- Запрещено архивировать корень песочницы и сам каталог `_exports`.
- Добавлены 7 тестов на большие файлы, слишком большие архивы, traversal, symlink escape и успешное создание ZIP.

### Импорт обучения
- Импорт одного файла из `training_inbox` ограничен 100 КБ; большие файлы отмечаются как ошибка вместо чтения целиком в память.

### Warehouse HTTP server
- Вместо неограниченного cached thread pool используется ограниченный пул: 2 базовых, максимум 8 потоков и очередь до 32 запросов.
- Ограничены также заголовки одного запроса: до 64 строк и 32 КБ суммарно.
- При перегрузке новое соединение закрывается, а не создаёт неограниченное число потоков.

### Голос и задачи
- Сохраняется маршрутизация естественных голосовых задач в многошаговый AgentRunner.
- Добавлены голосовые формулировки задач, браузерный поиск через Accessibility и сценарий работы с плитками Quick Settings.
- Запись экрана по-прежнему требует действия владельца и системного разрешения Android.

### MasterServer: проверка запроса до чтения тела
- Для всех маршрутов, кроме одноразового pairing endpoint, bearer-токен проверяется до чтения тела запроса. Неавторизованный клиент больше не заставляет сервер буферизовать тело до 1 МБ.
- Некорректные и повторяющиеся HTTP-заголовки отклоняются; `Content-Length` проверяется на корректное целое значение и лимит; `Transfer-Encoding` явно отклоняется (chunked не поддерживается).
- Некорректный JSON возвращает HTTP 400 вместо молчаливой подмены пустым объектом.

### BackupManager: ограничение и безопасное восстановление ZIP
- Резервное копирование и восстановление ограничено 1 000 ZIP entries (включая каталоги), 100 МБ суммарно и 10 МБ на один файл по умолчанию.
- Разрешены только файлы внутри `memory/` и `knowledge/`; запрещены абсолютные пути, `..`, обратные слеши, дубли путей, выход через canonical path и восстановление через существующие symlink-компоненты.
- Корень хранилища и каталог backups проверяются на symlink; ZIP создаётся под уникальным именем и атомарно финализируется. Каждый восстановленный файл сначала записывается во временный файл и переносится на место после проверки лимитов, чтобы превышение размера не оставляло частично записанный целевой файл.
- Добавлено 13 тестов: round-trip, Zip Slip для файлов и каталогов, лимит всех ZIP entries, превышение числа файлов, распакованный размер, слишком большой исходный файл, symlink исходного каталога и корня backup, preflight-проверка поздней вредоносной записи, запрет данных внутри ZIP-записей каталогов и проверка конфликтов с существующими путями.

### LocalMemoryStore, SkillLibrary и UserProfile
- Удалён fallback, который подменял повреждённый JSON пустым массивом/профилем; повреждённый или слишком большой файл теперь вызывает явную ошибку без изменения исходника.
- Введён общий `BoundedJsonFile`: проверка размера и структуры, временный файл, атомарное перемещение и fallback при неподдерживаемом atomic move.
- Лимиты: заметки — 500 записей / 8 МБ / 8 000 символов на запись; навыки — 300 записей / 16 МБ / 30 000 символов инструкций; профиль — 150 фактов / 1 МБ / 2 000 символов на факт.
- Добавлены 6 JVM тестов для CRUD/search, idempotent import, лимитов и сохранения повреждённых файлов.

### ChatArchive: защита истории диалогов
- Повреждённый JSON и архив больше 32 МБ теперь приводят к явной ошибке; исходный файл не заменяется пустым массивом.
- Запись выполняется через уникальный временный файл и атомарное перемещение с fallback, без прямой перезаписи действующего архива.
- Ограничения: 20 000 последних записей, 100 000 символов на сообщение, 32 МБ на архив; выдача recent/search ограничена.
- Добавлены 4 JVM regression tests: CRUD/search, сохранение повреждённого файла, отказ на oversized archive и clamping лимитов результатов.

### KnowledgeBase: защита файлов базы знаний
- Каталог базы знаний и каждый целевой путь проверяются через canonical path; символьные ссылки за пределы каталога отклоняются.
- Лимиты: 500 файлов, 2 МБ на файл, 50 МБ суммарно; поиск ограничивает размер одного читаемого файла и общий объём сканирования.
- Сохранение выполняется через временный файл и атомарное перемещение. Слишком длинный текст теперь отклоняется, а не молча обрезается.
- Добавлены 5 JVM regression tests на CRUD/search, traversal, лимит длины, количество файлов и symlink-каталог.

### AgentRunner: лимиты ответа и время выполнения
- Ограничен размер ответа модели: 64 КБ; размер аргументов одного инструмента — 24 КБ; длина имени инструмента — 80 символов.
- Для инструментов установлен deadline по умолчанию 45 секунд (настраиваемый внутри runner, с жёстким диапазоном 100 мс–180 секунд). Тайм-аут отмечает шаг как неудачный, поэтому последующий текст модели не может скрыть сбой.
- Отмена coroutine отражается статусом `CANCELLED`, а не обычным `FAILED`; ожидание подтверждения вынесено в interruptible IO bridge, поэтому отмена разблокирует сериализованную очередь ApprovalGate. Добавлены проверки timeout/cancellation и oversized JSON.
- Важно: deadline является кооперативным для suspend-инструментов. Синхронная операция, блокирующая поток и не реагирующая на отмену, может завершиться позже; для таких инструментов всё равно нужны собственные сетевые/IO timeouts.
- Подсчёт новых тестов по всему incremental hardening-пакету в этом аудите не суммируется: набор расширялся несколькими последовательными коммитами. Точные области покрытия и количество тестов по ключевым подсистемам приведены в соответствующих разделах выше.

## 3. Результаты анализа и ограничения

| Область | Результат |
|---|---|
| Песочница файлов | Canonical path check есть; добавлены регрессионные тесты на traversal и symlink |
| Web fetch | Добавлены URL/DNS-проверки, redirect-проверки и лимиты чтения |
| ZIP | Добавлены лимиты файлов/размера и временная сборка |
| ApprovalGate | Запросы сериализованы; Full Access — отдельный широкий переключатель владельца |
| Android Accessibility | Управляет только доступными Android accessibility-узлами, это не полноценное компьютерное зрение |
| Локальная модель | В README указаны Qwen2.5 0.5B и Qwen2.5-Coder 1.5B; сложность задач и качество ограничены размером модели |
| Локальная связь Master/Client | Текущий локальный HTTP не шифрует bearer token; использовать только в доверенной сети |
| Cloud relay | Исходящий WSS/HTTPS защищает транспорт до развёрнутого пользователем relay; сам relay нужно развернуть и проверить |
| Запись экрана | Android требует отдельного согласия для каждой MediaProjection-сессии; эта версия пишет микрофон/окружающий звук, а не внутренний звук других приложений |
| Фоновый микрофон | Подчиняется foreground-service и while-in-use правилам Android и ограничениям производителя |
| APK | Не подтверждён: GitHub Actions не запускал шаги сборки |

### DNS и web fetch после исправления

DNS-rebinding окно между предварительной проверкой и выбором socket route закрыто на уровне клиента: OkHttp получает уже проверенный список IP через custom `Dns` resolver, а `Proxy.NO_PROXY` исключает обход проверки через системный proxy. При смене DNS-ответа на частный/служебный адрес запрос отклоняется непосредственно в resolver. Это не заменяет общий сетевой sandbox: web-контент остаётся недоверенным, а unit tests не являются реальным сетевым penetration test.

### Сеть Master/Client

Локальный MasterServer использует HTTP на порту 8765; bearer-токен передаётся по локальной сети без TLS. Не использовать этот режим в публичных/чужих Wi-Fi. Для внешней сети предназначен пользовательский HTTPS/WSS relay. Локальный TLS с проверкой сертификата остаётся отдельной задачей.

### Full Access

Переключатель Full Access намеренно отключает внутренние запросы подтверждения для инструментов, помеченных как требующие approval. Он не выдаёт Android permissions и не обходит системные диалоги, sandbox или защищённые экраны. Оставлять выключенным, если не нужен широкий автономный режим.

## 4. Автоматическая проверка — блокер инфраструктуры

Последние GitHub Actions runs для PR #27 на текущем source-коммите:
- Android APK build: run `46191734268`
- Emulator smoke test: run `46191734210`

GitHub Actions API показывает для обоих jobs `runner_id = 0`, пустое `runner_name` и `steps = 0`. Checkout, Gradle, Kotlin, CMake и unit/instrumentation tests не запускались. Это инфраструктурный блокер назначения runner, а не доказательство ошибки Kotlin/NDK. Для диагностики нужен назначенный GitHub-hosted runner либо self-hosted runner с Android SDK/NDK.

## 5. Проверки, которые должны пройти до выпуска

### На CI
1. `:app:testDebugUnitTest`
2. `:app:assembleDebug`
3. `:app:connectedDebugAndroidTest` на API 35 emulator
4. Проверка наличия APK и отчётов тестов как workflow artifacts
5. Повторный запуск после устранения первой реальной ошибки сборки

### На реальных телефонах
1. Чистая установка и обновление поверх предыдущей версии.
2. OPPO CPH2205: микрофон, wake-word, русский TTS, выключенный экран, энергосбережение.
3. Разрешение и отказ в разрешении микрофона/уведомлений/Accessibility.
4. Запуск и остановка записи экрана, системная остановка через статусный индикатор, блокировка экрана.
5. Проверка файла MP4 в Movies/TwinAI и воспроизведение звука.
6. Работа без модели, после загрузки модели, при нехватке RAM и свободного места.
7. Проверка Full Access выключен/включён, отмена approval, тайм-аут и параллельные задачи.
8. Песочница: traversal, symlink, большие файлы, ZIP лимиты.
9. Master/Client: неверный pairing code, 401, переподключение, Wi-Fi/hotspot/VPN.
10. Cloud relay: реальное развёртывание, смена ключа, разрыв WSS, повторное подключение.

## 6. Статус

- Изменения исходников внесены в ветку PR #27.
- В hardening-пакете добавлены 46 регрессионных JVM-тестов: URL/DNS, файловые операции/ZIP, AgentRunner/ApprovalGate, резервные копии, история чатов, память/навыки/профиль и база знаний.
- Во всём текущем дереве исходников обнаружено 100 аннотаций `@Test` (99 JVM и 1 instrumentation smoke test); это подсчёт тестов в исходниках, не результат их выполнения.
- Проверка содержимого файлов и логики выполнена статически через исходники GitHub. Дополнительно собраны отдельные Kotlin smoke harnesses на основе текущей логики KnowledgeBase и BackupManager; они скомпилированы локальным Kotlin compiler. Проверены save/read/search/delete, traversal, symlink rejection, ZIP round-trip, Zip Slip directory entry и лимит ZIP entries. Это не компиляция всего Android-модуля. Это не заменяет Android Gradle build и не означает, что 95 тестов проекта выполнены.
- Unit tests не запускались: runner отсутствует.
- APK не собран и не приложен.
- Добавлен workflow `.github/workflows/source-package.yml`, который создаёт проверяемый `TwinAI_VIP.zip` и публикует его как GitHub Actions artifact; пока runner не назначается, ZIP artifact не создан.
- Реальное устройство не подключено и не проверено.
- Слияние в main не выполнялось.

Следующий release tag/versionCode следует повышать только после успешного CI и проверки на реальных устройствах.


## CI status — 2026-11-28 latest retry
- VIP source package run: `46193763447` — failed before any step; no ZIP artifact.
- Android APK run: `46193763522` — failed before any step; no APK artifact.
- Emulator smoke run: `46193763483` — failed before any step; no test artifact.
- All three were retried (attempt 2) and failed again within seconds with no runner steps. This does not indicate a Kotlin/Gradle compile error; the runner did not execute checkout or build commands.


## Follow-up — restore preflight (2026-11-28)
- Added a read-only first pass over the complete backup archive before any live file replacement.
- The preflight validates entry paths, duplicate names, symlinked ancestors, entry count, per-file expanded size and total expanded size while consuming the archive stream. A malformed or oversized later entry therefore fails before earlier entries can alter live data.
- Added a regression test that places a valid overwrite first and a traversal entry last, then verifies the original file remains unchanged.
- This is a preflight safety improvement, not a fully transactional multi-file commit: an I/O or filesystem failure during the subsequent apply pass can still leave some earlier files applied. Android/Gradle test execution remains unverified until Actions obtains a runner.
- Foreground-service types were corrected for API availability: the microphone type starts at API 30, while API 29 screen recording requests only `mediaProjection`. Two JVM policy tests were added; execution is pending an available Actions runner.


## Follow-up — archive path-type conflicts (2026-11-29)
- The restore preflight now tracks file entries and rejects an archive where one path is both a file and a parent directory for another entry, independent of ZIP entry order.
- This prevents a late path conflict from being discovered only during the apply pass after earlier files have already been replaced.
- Added one JVM regression test that verifies the earlier existing file remains unchanged when a later entry conflicts with a file/descendant path.
- GitHub Actions runs triggered by this commit again ended before executing any steps (jobs report no step list); APK, source ZIP artifact and Android tests remain unverified.
