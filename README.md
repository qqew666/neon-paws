# Neon Paws

Клиентский мод для **Minecraft Java Edition 1.21.1** с неоновой ASCII-заставкой и анимированными бойкиссерами. При первом открытии главного меню глаз из символов рассыпается в звёзды и появляется бойкиссер. В игре **F8** переключает розового и мятного бойкиссеров и скрывает HUD. Выбранный вариант сохраняется. Заставку можно пропустить левой кнопкой мыши, Enter или Esc.

**Главный разработчик** — [qqew666](https://github.com/qqew666).

Вдохновение для заставки — [ролик «In your eyes»](https://www.tiktok.com/@buildmeri/video/7699106958623706388). Спрайты и анимация сделаны для Neon Paws.

## Windows x64

1. Скачай **Neon-Paws.exe** со страницы [релизов](https://github.com/qqew666/neon-paws/releases/latest) и открой файл. Java 21 уже внутри EXE.
2. В **Настройках** введи Microsoft Application (client) ID, одобренный Mojang для Neon Paws. Кнопка **Установить игру** скачивает Minecraft и Fabric и ставит визуалы до входа в аккаунт.
3. Нажми **Играть**, введи код на сайте Microsoft и войди в аккаунт с доступом к Minecraft Java Edition. Neon Paws проверит профиль и запустит Minecraft напрямую.

Готовый EXE пока поставляется без Client ID. Для входа нужен публичный клиент Microsoft Entra с поддержкой личных аккаунтов и включённым Device Code Flow. Его Application (client) ID нужно отправить на [проверку доступа к Minecraft API](https://aka.ms/mce-reviewappid). В лаунчер вводится только Client ID. Авторизация с паролем проходит на сайте Microsoft.

Игровая папка находится в `%APPDATA%\NeonPaws\game`. Лаунчер загружает файлы с официальных серверов Mojang и Fabric. Для первой установки потребуется около 1 ГБ загрузок. Лаунчер сохраняет сессию Microsoft только до закрытия окна.

## Установить только мод

1. Создай профиль Minecraft Java Edition **1.21.1** с [Fabric Loader 0.16.14 или новее](https://fabricmc.net/use/installer/).
2. Скачай `neon-paws-1.1.0.jar` из [релизов](https://github.com/qqew666/neon-paws/releases/latest) и [Fabric API для 1.21.1](https://modrinth.com/mod/fabric-api/version/0.115.6%2B1.21.1). Положи оба JAR в `mods` этого профиля.
3. Запусти игру. Клавишу переключения можно поменять в настройках управления, в группе **Neon Paws**.

## Сборка

На JDK 21 выполни `./gradlew build` или `gradlew.bat build` в Windows. Мод и JAR лаунчера появятся в `build/libs/`. Команда `./gradlew runClient` открывает среду разработки Minecraft для проверки мода.

Для сборки Windows EXE из Linux с Go 1.22 или новее выполни `./launcher/windows/build.sh build/libs/neon-paws-launcher-1.1.0.jar`. Файл появится в `build/windows/Neon-Paws.exe`. Скрипт проверяет контрольную сумму [Eclipse Temurin JRE 21](https://github.com/adoptium/temurin21-binaries/releases/tag/jdk-21.0.13.1%2B2). В состав EXE входят его лицензионные файлы. Fabric API и Gson распространяются под Apache License 2.0, тексты лицензий включены в JAR лаунчера.

Изображения для мода и лаунчера лежат в `src/main/resources/assets/neonpaws/textures`. Для их повторной генерации запусти `python art/render.py` с Pillow 11 или новее.
