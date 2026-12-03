# Strim (IRC-client)

<p align="center">
  <img src="https://img.shields.io/badge/Java-25-f89820?logo=openjdk&logoColor=white" alt="Java">
  <img src="https://img.shields.io/badge/JavaFX-21.0.6-58a6ff" alt="JavaFX">
  <img src="https://img.shields.io/badge/Maven-build-C71A36?logo=apachemaven&logoColor=white" alt="Apache Maven">
  <img src="https://img.shields.io/badge/SQLite-3.46.1-003B57?logo=sqlite&logoColor=white" alt="SQLite">
</p>

# Ідея

Strim — настільний клієнт для IRC-чатів, де користувач вказує адресу й порт сервера, підключається
із шифруванням TLS або без нього, спілкується в каналах і приватних діалогах та керує каналами
командами або мишею. Історія повідомлень зберігається локально.

Клієнт працює напряму з протоколом IRC через TCP/TLS-сокети, без сторонніх IRC-бібліотек.

## Скріншот

![Інтерфейс Strim](docs/screenshot.jpg)

## Основні можливості

### Підключення

- TCP або **TLS** (перемикач сам змінює порт 6697 ↔ 6667);
- вхід через **SASL** або NickServ (`/register`, `/identify`);
- збережені профілі підключення;
- тайм-аут 10 с і до 5 спроб перепідключення з відновленням каналів.

### Спілкування

- канали та приватні діалоги у вкладках з лічильником непрочитаних;
- `/me`, NOTICE, кольорові нікнейми, події входу та виходу;
- довгі повідомлення автоматично розбиваються на частини по словах;
- історія: під час відкриття вкладки підвантажуються останні **200 повідомлень** попередніх сесій;
- експорт історії вкладки у `.txt` (UTF-8).

### Керування каналом

- топік, режими, запрошення, kick / ban / kickban, op / voice;
- метадані каналу одним блоком (`/metadata`), інформація про користувача (`/whois`);
- вікно списку каналів сервера з пошуком;
- контекстне меню модерації в списку учасників;
- підказка рівнозначної IRC-команди після дії з меню (вмикається в «Вигляд»).

### Інтерфейс

- світла та темна теми;
- українська та англійська мови.

## Архітектура

Базовий пакет — `ua.kpi.ircclient`:

| Пакет | Вміст |
|---|---|
| `app` | точка входу `IrcClientApp` |
| `ui` | інтерфейс `IMessageHandler`, розмітка та стилі |
| `ui.controller` | головне вікно: контролер, панелі, команди, обробка відповідей сервера |
| `service` | `IrcClientService`, `IrcClientBuilder` |
| `network` | з'єднання (TCP, TLS), `ConnectionManager`, потік читання |
| `network.factory` | фабрики з'єднань |
| `protocol` | розбір і обробка IRC-повідомлень |
| `operation` | команди протоколу та їх надсилання |
| `data` | SQLite: профілі, історія повідомлень |

## Шаблони проєктування

| Патерн | Реалізація | Застосування |
|---|---|---|
| **Singleton** | `ConnectionManager` | єдине активне з'єднання на застосунок |
| **Builder** | `IrcClientBuilder` | покрокове створення `IrcClientService` |
| **Abstract Factory** | `IConnectionFactory`, `PlainConnectionFactory`, `TlsConnectionFactory` | узгоджений набір з'єднання, читача та записувача |
| **Template Method** | `IrcMessageProcessor` та нащадки | спільний порядок обробки рядка сервера |

Архітектура взаємодії з IRC-сервером — **Client-Server** через одне постійне TCP/TLS-з'єднання.

## Технології

| Технологія | Роль |
|---|---|
| **Java 25** | мова та платформа (`maven.compiler.release=25`) |
| **JavaFX 21** | графічний інтерфейс (`javafx-controls`, `javafx-fxml`) |
| **Java Sockets / SSLSocket** | мережева взаємодія за протоколом IRC |
| **SQLite** | локальна база (`sqlite-jdbc 3.46.1.3`) |
| **Maven** | збірка, `javafx-maven-plugin 0.0.8` для запуску |

## Взаємодія з сервером

Клієнт працює з будь-яким IRC-сервером; перевірочний — `irc.libera.chat:6697` (TLS).

| Команда клієнта | Протокол IRC | Призначення |
|---|---|---|
| `/server <адреса> [порт\|+порт]` | `NICK`, `USER` | підключитися |
| `/register`, `/identify` | `PRIVMSG NickServ` | реєстрація та вхід |
| `/nick` | `NICK` | змінити нікнейм |
| `/join`, `/part`, `/close` | `JOIN`, `PART` | увійти в канал або вийти |
| `/msg`, `/query`, `/me`, `/notice` | `PRIVMSG`, `NOTICE` | повідомлення |
| `/list` | `LIST` | список каналів |
| `/topic`, `/names`, `/metadata`, `/whois` | `TOPIC`, `NAMES`, `MODE`, `WHOIS` | інформація |
| `/invite`, `/kick`, `/ban`, `/unban`, `/kickban` | `INVITE`, `KICK`, `MODE ±b` | модерація |
| `/op`, `/deop`, `/voice`, `/devoice`, `/mode` | `MODE` | права та режими |
| `/away`, `/raw`, `/quit` | `AWAY`, довільний рядок, `QUIT` | інше |

Локальні команди: `/help`, `/export`, `/clear`, `/theme <light|dark>`, `/lang <uk|en>`.
Повний синтаксис показує `/help`. `//текст` надсилає повідомлення, що починається з `/`.

## Локальні дані

| Шлях | Призначення |
|---|---|
| `irc_client.db` (у робочій папці) | SQLite: профілі, канали, історія повідомлень, налаштування |

База створюється автоматично під час першого запуску. Паролі в ній не зберігаються.

## Збірка та запуск

**Вимоги:** JDK 25, Apache Maven (або вбудований в IntelliJ IDEA).

```bash
mvn javafx:run
```

В IntelliJ IDEA: відкрити папку → **Load Maven Project** → Maven → Plugins → `javafx:run`.

## ⌨️ Керування

| Клавіша | Дія |
|---|---|
| `Enter` | надіслати повідомлення або команду |
| `Tab` | доповнити нікнейм або команду |
| подвійний клік по учаснику | відкрити приватний діалог |
| подвійний клік у списку каналів | приєднатися до каналу |

## Структура проєкту

```
irc_client/
├── pom.xml
├── docs/                          # документація та скріншот
└── src/main/
    ├── java/
    │   ├── module-info.java
    │   └── ua/kpi/ircclient/
    │       ├── app/               # точка входу JavaFX
    │       ├── ui/
    │       │   └── controller/    # головне вікно, розділене на частини
    │       ├── service/           # оркестратор клієнта та Builder
    │       ├── network/           # з'єднання та фабрики
    │       ├── protocol/          # IRC-повідомлення
    │       ├── operation/         # команди протоколу
    │       └── data/              # SQLite-сховище
    └── resources/ua/kpi/ircclient/
        ├── ui/                    # main-view.fxml, теми CSS
        └── service/               # messages_en.properties
```
