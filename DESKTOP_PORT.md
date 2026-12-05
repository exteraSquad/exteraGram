# План переноса exteraGram в Telegram Desktop

> **Статус: экспериментальный plugin hook patch и Windows build flow подготовлены; бинарник пока не собран.** Этот репозиторий — Android-клиент на Java/Kotlin и Android UI. Исходники Telegram Desktop не включаются в репозиторий; для работы закреплена версия upstream, которую можно получить скриптом `desktop-port/prepare_upstream.sh`. Android APK нельзя «пересобрать для ПК», а код экранов и Android API нельзя напрямую скомпилировать в Telegram Desktop. Инвентаризация ниже — план, а не уже реализованный перенос.

## Цель

Переносить функции в **Telegram Desktop** (официальный клиент на C++/Qt), сохраняя его аккаунт, синхронизацию и базовый интерфейс. Это будет отдельная реализация функций по поведению, а не перенос Android-кода строка в строку. Целевые Windows, macOS и Linux следует поддерживать в рамках платформ Telegram Desktop.

## Инвентаризация функций Android exteraGram

Оценки относятся к возможности повторно реализовать функцию в Desktop, а не к наличию готового совместимого кода.

| Приоритет | Функции exteraGram | Android-реализация | Что переносить в Desktop / ограничения |
|---|---|---|---|
| P0 — начать с этого | Расширенные настройки внешнего вида, чатов и навигации | `messenger/preferences`, `messenger/drawer`, настройки и превью в `messenger/components` | Переносимая логика настроек и большая часть поведения. Нативные Android-ячейки/анимации заменяются Qt-виджетами и Desktop-предпочтениями. |
| P0 | Перевод сообщений и провайдеры | `messenger/translator` | Перенести выбор провайдера, запросы, обработку ошибок и форматирование; отдельно проверить требования провайдеров, сеть и хранение ключей на Desktop. |
| P0 | Экспорт сообщений/данных и бэкапы | `messenger/export`, `messenger/messageexport`, `messenger/backup` | Хорошо переносится как продуктовая функция, но файловые диалоги и доступ к данным должны использовать API Telegram Desktop. Импорт/экспорт нужно тестировать на больших чатах и медиа. |
| P1 | Фильтр рекламы в веб-контенте | `messenger/adblock` | Переносимы правила/подписки и большая часть алгоритмов. Android WebView и native-интероп заменить на используемый Desktop webview/сетевой слой; проверить, что фильтрация не ломает сайты. |
| P1 | Расширенные реакции и оформление профиля | `messenger/reactions`, `messenger/profilecolor`, `messenger/badges`, `messenger/regdate` | Перенос возможен там, где Desktop уже имеет соответствующие точки UI и использует те же данные API. Не отображать серверные поля, которых нет в протоколе или аккаунте. |
| P1 | Inline-инструменты: математика, конвертация, курсы, часовые пояса | `messenger/inline` | Вычислительную логику можно вынести и покрыть тестами; подсказки/рендеринг переписать под Desktop composer. |
| P1 | AI: сервисы, роли, история, генерация ответа | `messenger/ai` | Переносятся общая модель сервисов и поток запросов. Настройки безопасности, сетевые прокси и локальные модели требуют отдельной Desktop-интеграции; нельзя переносить секреты пользователей. |
| P1 | Встроенный плеер, очередь, тексты песен, Canvas | `messenger/player` | Переносимы часть логики очереди, источников текстов и сопоставления обложек. Декодирование, аудиофокус, управление устройствами и UI должны опираться на Desktop audio stack. |
| P2 | Feed/лента каналов | `messenger/feed` | Требует встраивания в Desktop список чатов/навигацию и аккуратного использования MTProto; значительный UI и логика состояния. |
| P2 | Настройки прокси, защита и подтверждения | `messenger/proxy`, `messenger/security` | Часть поведения Desktop уже реализует сам. Сначала сравнить с upstream, не дублировать и не ослаблять его защитные подтверждения. |
| P2 | Значки приложения, иконки, формы стикеров/аватаров, pill stack | `messenger/appicons`, `messenger/icons`, `messenger/pillstack` | Возможны как Desktop-настройки/отрисовка; Android launcher icons, системные жесты и Android-specific UI напрямую не переносятся. |
| Ограниченная совместимость уже начата | Python plugins, method hooks и Elyx runtime | `src/full/...`, `plugins-pysdk/` | Qt/C++ patch вызывает desktop Python-host для plain-text `on_send_message_hook`, сохраняя часть имён `BasePlugin`/`HookResult` и `.plugin` формата. Android Java/Xposed/UI APIs, `client_utils` и Elyx hooks не переносятся; для них нужна отдельная реализация. |
| Платформенные замены | Камера, уведомления, обновления, диалоги/шаринг файлов | `messenger/camera`, `messenger/notifications`, `messenger/updater`, `ExteraFileHandler.kt` | Использовать соответствующие Desktop API; Android-поведение не копировать. |

## Предлагаемые этапы

1. **Закрепить upstream Telegram Desktop.** Выбрать поддерживаемый upstream-коммит и способ доставки изменений (собственный fork либо отдельный patch set). Не копировать весь Desktop исходный код в Android-репозиторий.
2. **Собрать Desktop без изменений.** Повторить поддерживаемую upstream-сборку, зафиксировать платформы и тестовый процесс, затем создать отдельный раздел/пакет exteraGram в C++/Qt.
3. **Перенести P0 по одному вертикальному срезу.** Для каждой функции: настройки, UI, обработка данных, миграция/хранение предпочтений, тесты и проверка на всех целевых ОС.
4. **Добавить P1 только после инвентаризации upstream.** Избежать конфликтов с уже существующими Desktop-функциями и повторно использовать протокол/сетевой слой Desktop.
5. **Развивать Desktop plugins отдельно от Android hooks.** Ограниченный hook для plain-text отправки и открытие папки плагинов уже реализованы в patch. Дальше нужны сборка/ручная проверка, экран списка и управления плагинами, лог ошибок и расширение событий. Сохранять предупреждение: Python-код исполняется с полномочиями пользователя; Android Java/Xposed API не поддерживается.

## Необходимые критерии готовности

- Desktop-исходники и upstream-коммит закреплены; изменения собираются в Windows, macOS и Linux согласно заявленной поддержке.
- Изменения не нарушают авторизацию, синхронизацию, существующие данные и обновление Telegram Desktop.
- Новые настройки хранятся через Desktop-механизмы и имеют безопасные значения по умолчанию.
- Сетевые функции проверены на ошибках, таймаутах, прокси и отключённых/недоступных провайдерах.
- Есть тесты для переносимой логики и ручной чек-лист для UI/доступности.
- Использование имени и графики exteraGram соответствует `ADDITIONAL_TERMS.md`.

## Текущая работа и следующий технический шаг

Закреплён upstream-коммит Telegram Desktop в `desktop-port/upstream.json`; `desktop-port/prepare_upstream.sh` готовит отдельную рабочую копию с submodules и накладывает patch set. Добавлены Linux build entry point (`desktop-port/build_linux.sh`) и Windows build/package scripts (`desktop-port/build_windows.ps1`, `desktop-port/package_windows.ps1`). Qt/C++ patch запускает отдельный Python host, предоставляет Android-inspired subset (`BasePlugin`, `HookResult`, `HookStrategy`, `AppEvent`, keyword/attribute `params`) для plain-text `on_send_message_hook`, передаёт реальный индекс аккаунта и предлагает открыть plugin folder в Advanced settings с предупреждением о доверии. Windows ZIP включает Python 3.11 x64 runtime; auto-update upstream отключён, чтобы fork не заменялся официальной сборкой. Это ограниченный API, а не полный Android SDK порт.

Patch прошёл `git apply --check` и применение на чистом pinned worktree; `git diff --check` чистый; 7 Python unit-тестов проходят. Windows-mode preparation полного pinned worktree с GitHub submodules прошла. Компиляцию/GUI-проверку всё ещё нельзя выполнить в этой среде: отсутствуют PowerShell, CMake и Windows compiler toolchain; ZIP и бинарник не созданы. Следующий обязательный этап — запустить `desktop-port/build_windows.ps1` в Windows x64 Developer PowerShell с Visual Studio, Python 3.10 + Python launcher/3.11 x64, Git for Windows и введёнными локально API credentials, затем устранить compile/runtime ошибки по её результатам. До этой сборки считать патч компилируемым нельзя.
