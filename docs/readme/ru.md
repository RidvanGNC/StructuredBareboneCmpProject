# Structured Barebone CMP Project

Шаблон — это одно приложение на Kotlin Multiplatform и Compose с точками входа для Android, iOS и
desktop.

**Web:** в этом репозитории нет веб-клиента. Начните с отдельной базы React
(`BaseReactFrontendProject`): общим является только API-контракт, а не UI или data-слой.

> **iOS не проверен.** Код для iOS компилируется, но приложение ни разу не собиралось и не запускалось ни в
> симуляторе, ни на устройстве. Это делает задание `ios` в `.github/workflows/ci.yml` на Mac; считайте iOS
> непроверенным, пока задание не пройдёт хотя бы раз, затем удалите это предупреждение. Чтобы отключить
> задание (минуты macOS дороже), задайте переменную репозитория `IOS_CI` со значением `false`.

## Быстрый старт

```bash
gradlew.bat :androidApp:assembleDebug
gradlew.bat :desktopApp:run
```

Используйте JDK 17+.

Demo Operations Workspace использует только локальные fixture-данные. Базовый проект
single-tenant; multi-tenant подключается явно через `:packages:tenant`. Начните с
[документации tenant](../tenant-architecture.md) и [API-контракта](../../contracts/README.md). Демо-экраны переключаются между английским и
турецким; выбор сохраняется на устройстве (см. раздел о локализации в архитектурных решениях).
