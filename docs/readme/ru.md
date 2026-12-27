# Structured Barebone CMP Project

Шаблон — это одно приложение на Kotlin Multiplatform и Compose с точками входа для Android, iOS и
desktop.

**Web:** в этом репозитории нет веб-клиента. Начните с отдельной базы React
(`BaseReactFrontendProject`): общим является только API-контракт, а не UI или data-слой.

> **iOS не проверен.** Код для iOS компилируется, но приложение ни разу не собиралось и не запускалось ни в
> симуляторе, ни на устройстве. Это делает задание `ios` в `.github/workflows/ci.yml` на Mac; считайте iOS
> непроверенным, пока задание не пройдёт хотя бы раз, затем удалите это предупреждение. Чтобы отключить
> задание (минуты macOS дороже), задайте переменную репозитория `IOS_CI` со значением `false`.

## Платформы

| Платформа | Пакет | Где хранятся токены входа |
| --- | --- | --- |
| Android | APK и AAB | Зашифрованный файл, ключ в Android Keystore |
| Windows desktop | MSI (единственный пакет для desktop) | Файл, зашифрованный Windows (DPAPI) |
| macOS и Linux desktop | Нет; запуск через Gradle для разработки, не проверялся | **Незашифрованный** файл, доступный только владельцу |
| iOS | Нет в процессе релиза; не проверено | Keychain |

Продукту для пользователей macOS или Linux сначала нужны свой установщик и шифрованное хранилище токенов: см.
[руководство data](../../data/README.md) и [руководство desktop](../../desktopApp/README.md).

## Новый продукт

```bash
scripts\setup.cmd new          # Windows: задаёт вопросы и пишет в новую папку
scripts/setup.sh new           # Linux, macOS
scripts/setup.sh new ../field-notes --yes --name "Field Notes" --id com.example.field_notes --packages account
```

Нужны git и JDK 17+. Тот же инструмент устанавливает, убирает и создаёт модули: [руководство](../../tools/setup/README.md).

## Быстрый старт

```bash
gradlew.bat :androidApp:assembleDebug
gradlew.bat :desktopApp:run
```

Используйте JDK 17+.

Demo Operations Workspace использует только локальные fixture-данные. Все примеры находятся в одном модуле,
[`packages/sample`](../../packages/sample/README.md); там же описано, как его удалить;
приложение и тесты работают и без него. Базовый проект
single-tenant; multi-tenant подключается явно через `:packages:tenant`. Начните с
[документации tenant](../tenant-architecture.md) и [API-контракта](../../contracts/README.md). Демо-экраны переключаются между английским и
турецким; выбор сохраняется на устройстве (см. раздел о локализации в архитектурных решениях).

| Решение | По умолчанию | Прочитать перед изменением |
| --- | --- | --- |
| Регистрация, пароль и сессии | Необязательный пакет `:packages:account`, не установлен | [руководство пакета account](../../packages/account/README.md) |
| Вход по ключу устройства вместо учётной записи | Необязательный пакет `:packages:device`, не установлен; несовместим с пакетом account | [руководство пакета device](../../packages/device/README.md) |
| Изображения с сервера | Необязательный пакет `:packages:images`, не установлен | [пакет images](../../packages/images/README.md) |
