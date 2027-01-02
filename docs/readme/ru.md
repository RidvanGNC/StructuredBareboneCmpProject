<p align="center">
  <img src="../../docs/images/logo.svg" alt="Логотип CMP" width="336">
</p>

<h1 align="center">Structured Barebone CMP</h1>

<p align="center">Отправная точка для приложений под Android, iOS и Windows на Kotlin Multiplatform и Compose.</p>

<p align="center"><a href="#быстрая-установка">Быстрая установка</a> · <a href="#запуск">Запуск</a> · <a href="#что-уже-готово">Что уже готово</a> · <a href="#разработка">Разработка</a> · <a href="#документы">Документы</a></p>

<p align="center"><a href="../../README.md">English</a> · <a href="tr.md">Türkçe</a> · <b>Русский</b> · <a href="zh.md">中文</a></p>

Один код для трёх платформ: вход, навигация, темы, языки и тесты уже готовы. Оставьте проект небольшим или добавьте модулями
учётные записи, изображения и работу с несколькими организациями.

Веб-клиента здесь нет. Отдельная база React (`BaseReactFrontendProject`) использует тот же API-контракт, но не общий код.

## Быстрая установка

Нужны [git](https://git-scm.com/downloads) и [JDK 17 или новее](https://adoptium.net/), а для сборки приложения ещё и
[Android SDK](https://developer.android.com/studio).

```bash
git clone https://github.com/RidvanGNC/StructuredBareboneCmpProject.git
cd StructuredBareboneCmpProject
```

Затем откройте меню. Первый запуск занимает одну-две минуты.

<table align="center">
  <tr><th align="left">Система</th><th align="left">Как открыть меню</th></tr>
  <tr><td>Windows</td><td>Дважды щёлкните <code>scripts\setup.cmd</code> или в терминале: <code>.\scripts\setup.cmd</code></td></tr>
  <tr><td>macOS, Linux</td><td><code>scripts/setup.sh</code></td></tr>
</table>

<kbd>↑</kbd> <kbd>↓</kbd> выбирают, <kbd>Space</kbd> отмечает, <kbd>Enter</kbd> ведёт дальше, <kbd>Esc</kbd> возвращает назад. Не уверены? Нажмите <kbd>Enter</kbd>:
рекомендуемый ответ уже выбран. Меню на английском языке.

<p align="center">
  <img src="../../docs/images/setup-menu.png" alt="Меню установки в терминале: уже данные ответы и выбор необязательных модулей" width="720">
</p>

Меню записывает ваше приложение в новую папку с собственным именем, идентификатором и репозиторием git. В этой папке ничего не
меняется, а в новой не остаётся имени шаблона.

<details>
<summary>Без меню: одна команда</summary>

```bash
scripts/setup.sh new ../field-notes --yes --name "Field Notes" --id com.example.field_notes --packages account
```

`--yes` ничего не спрашивает; пропущенный параметр получает значение по умолчанию. В Windows пишите `scripts\setup.cmd`.

| Параметр | Значение |
| --- | --- |
| `--platforms android,desktop,ios` | какие приложения; по умолчанию все |
| `--backend https://api.example.com` | адрес бэкенда; по умолчанию нет |
| `--accounts auto\|none\|optional\|required` | вход; по умолчанию обязателен с бэкендом и выключен без него |
| `--language system\|en\|tr` | первый язык; по умолчанию язык устройства |
| `--packages account,images,tenant` | необязательные модули; по умолчанию ни одного |
| `--no-sample`, `--no-maintenance`, `--no-git` | без примеров страниц, еженедельных обновлений или репозитория git |
| `--dry-run` | показать, что произойдёт, и ничего не записывать |
| `--plain` | вопросы построчно, без меню (удобно и для программы чтения с экрана) |

Все параметры: [инструмент установки](../../tools/setup/README.md).

</details>

## Запуск

Команды работают и в этой папке, и в созданном приложении. В PowerShell пишите `.\gradlew` вместо `./gradlew`.

```bash
./gradlew :desktopApp:run              # окно на компьютере
./gradlew :androidApp:installDebug     # устройство или эмулятор Android
./gradlew generateIosConfig            # iOS, на Mac; затем откройте iosApp/iosApp.xcodeproj
```

Без адреса бэкенда приложение показывает демонстрационные данные. Реальных пользователей оно не впускает и прав не выдаёт.

| Платформа | Пакет | Состояние |
| --- | --- | --- |
| Android | APK, AAB | собрано и проверено тестами |
| Windows | MSI | собрано и проверено тестами; сам установщик ещё не запускали |
| iOS | пока нет | общий код компилируется; **само приложение здесь не тестируется**, см. ниже |
| macOS, Linux | нет | только для разработки; токены входа хранятся там **без шифрования** |

> [!IMPORTANT]
> **iOS в этом репозитории не тестируется.** Прежде чем полагаться на эту версию, соберите приложение и запустите тесты в своей среде:
> на Mac с Xcode или в своём репозитории GitHub, где задание `ios` из [ci.yml](../../.github/workflows/ci.yml) делает и то и другое.

## Что уже готово

- **Каркас приложения.** Навигация для телефонов и широких окон, светлая и тёмная темы, английские и турецкие тексты.
- **Вход.** Почта и пароль, обновляемые сессии, токены, зашифрованные средствами Android, Windows или iOS.
- **Бэкенд.** Клиент для контракта OpenAPI: повторы, понятные ошибки и проверка устаревших версий.
- **Правила под тестами.** Забытую регистрацию, цвета и тексты прямо в коде находит тест, а не ревью.
- **Релизы.** Рабочий процесс собирает файлы Android (подписанные, когда вы добавите свой ключ) и неподписанный установщик Windows как
  черновик релиза. Это шаблон для вашего репозитория, здесь он не запускался.
- **Обновления.** В Windows `scripts\maintenance.cmd run` готовит один проверенный коммит с новыми версиями библиотек и ничего не отправляет.
  Запускаете его вы, например раз в неделю; нужны Docker, act и Claude Code.

Необязательные модули попадают в приложение, только если их выбрать:

| Модуль | Что добавляет |
| --- | --- |
| [`account`](../../packages/account/README.md) | регистрация, сброс и смена пароля, сессии, удаление учётной записи |
| [`device`](../../packages/device/README.md) | вход по ключу сопряжённого устройства; заменяет `account` |
| [`images`](../../packages/images/README.md) | изображения с сервера, с кэшем |
| [`tenant`](../../packages/tenant/README.md) | несколько организаций, у каждой свои функции |
| [`sample`](../../packages/sample/README.md) | примеры страниц; единственный модуль, установленный сразу |

## Разработка

```bash
./gradlew jvmTest test                                    # тесты
./gradlew -q :tools:ci:run --args="local"                 # основное задание CI на этом компьютере; нужны Docker и act
```

Перед коммитом выполните задачи из [ci.yml](../../.github/workflows/ci.yml). Новая страница с текстами и тестами:
`scripts/setup.sh feature new <имя>`.

## Документы

| Тема | Документ |
| --- | --- |
| Решения и их причины | [docs/architecture-decisions.md](../../docs/architecture-decisions.md) |
| Страницы, меню, права, ссылки | [navigation/README.md](../../navigation/README.md) |
| Клиент бэкенда, сессии, защищённое хранилище | [data/README.md](../../data/README.md) |
| Цвета, размеры, собственный бренд | [theme/README.md](../../theme/README.md) |
| Несколько организаций | [docs/tenant-architecture.md](../../docs/tenant-architecture.md) |
| API-контракты | [contracts/README.md](../../contracts/README.md) |
| Файлы релиза и подпись | [docs/release.md](../../docs/release.md) |
| Номера версий | [VERSIONING.md](../../VERSIONING.md) |
| Инструмент установки и модули | [tools/setup/README.md](../../tools/setup/README.md) |
| Локальный CI и еженедельные обновления | [tools/ci/README.md](../../tools/ci/README.md) |
| Правила для ИИ | [AGENTS.md](../../AGENTS.md) |

## Лицензия

[MIT](../../LICENSE): бесплатно для личного и коммерческого использования; код можно изменять, а созданное — продавать. В копии этого репозитория строка об авторских правах сохраняется. В продукт, созданный инструментом установки, добавлять её не нужно; его лицензию выбираете вы.
