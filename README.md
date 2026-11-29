# Nex OS (тест 0.1)

Образ Android 14 GSI + NexSetup (экран первой настройки: Обычный/Программист, список приложений).

## 1. Залить файлы
GitHub → New repository `nex-os` → загрузить все файлы (включая папку `.github`).

## 2. Положить свой GSI
Releases → Draft a new release → тег `gsi` → прикрепить zip (или system.img) Android 14 GSI ARM64 без GMS → Publish.
(Лимит GitHub на файл в релизе: 2 ГБ.)

## 3. Собрать образ
Actions → **Build Nex OS image** → Run workflow:
- `release_tag`: gsi
- `mode`: `full` (NexSetup вместо Provision, запуск на первой загрузке) или `safe` (если full не грузится)

Результат: артефакт `NexOS-system-img` (и релиз `nexos-build-N`, если файл < 2 ГБ).

## 4. Запуск
AndVM → Импорт ROM → `NexOS-system.img`.

Если сборка упала, открой шаг с красным крестиком и скинь последние строки лога.

## Что в образе (v0.2)
- Предустановлены (из репозитория F-Droid во время сборки): F-Droid, Aurora Store, DuckDuckGo (браузер), Fossify Gallery/Calendar/Clock/Contacts/Phone/Messages
- Старые AOSP-приложения (Gallery2, Calendar, DeskClock, Contacts, Dialer, Messaging) удаляются только если замена скачалась
- Старый поиск (QuickSearchBox) удалён
- NexSetup: галочки на одном экране, автоустановка выбранного; Play-приложения через Aurora Store
- Обои, загрузочная анимация и иконка NexSetup из логотипа Nex OS

## v0.3
- Камера: Fossify Camera вместо AOSP Camera2
- NexSetup: «Установить выбранное» / «Установить всё» / «Пропустить»; установка идёт в фоновом сервисе, можно нажать «Продолжить» и не ждать
- После завершения NexSetup отключает свой вход и больше не открывается на этом устройстве
