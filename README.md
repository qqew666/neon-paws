# Neon Paws

Клиентский мод для **Minecraft Java Edition 1.21.1** с неоновой ASCII-заставкой и анимированными бойкиссерами. При первом открытии главного меню глаз из символов рассыпается в звёзды и появляется бойкиссер. В игре клавиша **F8** переключает розового и мятного бойкиссеров и скрывает HUD. Выбранный вариант сохраняется. Заставку можно пропустить левой кнопкой мыши, Enter или Esc.

**Главный разработчик** — [qqew666](https://github.com/qqew666).

Вдохновение для заставки — [ролик «In your eyes»](https://www.tiktok.com/@buildmeri/video/7699106958623706388). Спрайты и анимация сделаны для Neon Paws.

## Через лаунчер Neon Paws

1. Установи [Java 21](https://adoptium.net/temurin/releases/?version=21) и [Prism Launcher](https://prismlauncher.org/download/). Добавь аккаунт Microsoft с Minecraft Java Edition в Prism.
2. Скачай `neon-paws-launcher-1.0.1.jar` со страницы [релизов](https://github.com/qqew666/neon-paws/releases/latest). Открой файл двойным щелчком или командой `java -jar neon-paws-launcher-1.0.1.jar`.
3. Нажми **Играть**. Neon Paws создаст профиль **Neon Paws** в Prism, установит мод и Fabric API и передаст Prism запуск игры. Prism скачает файлы Minecraft и Fabric при первом запуске.

Если Prism установлен в нестандартную папку, открой **Настройки** и укажи его исполняемый файл или `.app`. При необходимости укажи корневую папку данных Prism. Её можно открыть в Prism через **Folders → Launcher Root**. Если Prism уже открыт и ещё не видит профиль, перезапусти Prism и снова нажми **Играть**.

## Через любой лаунчер с Fabric

1. Создай профиль Minecraft Java Edition **1.21.1** с [Fabric Loader 0.16.14 или новее](https://fabricmc.net/use/installer/).
2. Скачай `neon-paws-1.0.1.jar` из [релизов](https://github.com/qqew666/neon-paws/releases/latest) и [Fabric API для 1.21.1](https://modrinth.com/mod/fabric-api/version/0.115.6%2B1.21.1). Положи оба JAR в `mods` этого профиля.
3. Запусти игру. Клавишу переключения можно поменять в настройках управления, в группе **Neon Paws**.

## Сборка из исходников

Нужен JDK 21. Выполни `./gradlew build` в Linux или macOS либо `gradlew.bat build` в Windows. Мод и лаунчер появятся в `build/libs/`. Команда `./gradlew runClient` открывает среду разработки Minecraft для проверки мода.

Изображения для мода и лаунчера лежат в `src/main/resources/assets/neonpaws/textures`. Для их повторной генерации запусти `python art/render.py` с Pillow 11 или новее.

Fabric API входит в JAR лаунчера на условиях Apache License 2.0. Текст лицензии находится внутри вложенного JAR.
