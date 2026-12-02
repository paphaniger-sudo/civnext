# CivNext

Сервер Minecraft в стиле CivCraft: исходники плагина CivNext, серверы и их конфиги.
Это копия папки `C:\mc` (2 декабря 2026). Распаковывать её нужно обратно в `C:\mc`:
скрипты ссылаются на абсолютные пути вида `C:\mc\jdk-25`.

## Что где

| Папка | Что это |
|---|---|
| `civnext-test/` | Основной сервер разработки (Paper 26.2). **Исходники плагина: `civnext-test/src/CivNext`** (`build.ps1`, `src/`, `libs/`, `tools/`) |
| `civnext-public/` | Публичный сервер (Paper 1.21.11) вместе с мирами `world`, `world_nether`, `world_the_end` |
| `civnext-scratch/` | Черновой сервер (Paper 26.2) |
| `civnext-189/` | Версия под 1.8.9 (PandaSpigot), исходник лежит в `civnext-1.8.9-src.zip` |

## Чего здесь нет и как это вернуть

- **JDK 25.** Скачайте Temurin JDK 25 (https://adoptium.net) и распакуйте в `C:\mc\jdk-25`.
  Этот путь используют `civnext-test/start.bat` и `build.ps1`.
- **`libraries/`, `versions/`, `cache/`, `plugins/.paper-remapped/`.** Paper сам скачает и создаст их
  при первом запуске `paper.jar`. Перед сборкой плагина один раз запустите сервер:
  `build.ps1` берёт classpath из `versions/` и `libraries/`.
- **Файлы Mojang** (`cache/mojang_*.jar`, клиент Minecraft `plugins/CivNext/webmap/client.jar`)
  убраны, потому что их нельзя распространять. Серверный jar Paper скачает сам. Клиентский jar для веб-карты
  положите вручную в `civnext-test/plugins/CivNext/webmap/client.jar`
  (клиентский jar Minecraft той же версии из `.minecraft\versions`).
- **Миры `civnext-test/world` и `civnext-scratch/world`.** Они весят несколько ГБ и в GitHub не помещаются.
  Без них сервер при запуске создаст новый мир.
- **Бэкапы** (`civnext-test/backups`, `*.jar.bak-*`) и папка `_downloads`.
- **`management-server-secret`** в `server.properties` стёрт, сервер сгенерирует новый.

## Сборка плагина

```powershell
cd C:\mc\civnext-test\src\CivNext
powershell -File build.ps1 -Install
```

## Восстановление на новом ПК

```powershell
git clone https://github.com/paphaniger-sudo/civnext C:\mc
# + JDK 25 в C:\mc\jdk-25, затем:
C:\mc\civnext-test\start.bat
```
