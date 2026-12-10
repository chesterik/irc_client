<h1 align="center">Strim - IRC-клієнт</h1>

<p align="center">
  <img src="https://img.shields.io/badge/Java-25-f89820?logo=openjdk&logoColor=white" alt="Java">
  <img src="https://img.shields.io/badge/JavaFX-25-58a6ff" alt="JavaFX">
  <img src="https://img.shields.io/badge/Maven-build-C71A36?logo=apachemaven&logoColor=white" alt="Apache Maven">
  <img src="https://img.shields.io/badge/SQLite-3.46.1-003B57?logo=sqlite&logoColor=white" alt="SQLite">
</p>

<p align="center"><b>Українська</b> · <a href="docs/README.en.md">English</a></p>

Strim - це настільний клієнт для IRC-чатів. Користувач вказує адресу й порт сервера, підключається
із шифруванням TLS або без нього, спілкується в каналах і приватних діалогах та керує каналами
командами або мишею. Клієнт працює напряму з протоколом IRC через TCP/TLS-сокети, а історію
повідомлень зберігає локально, тож після перезапуску видно, про що говорили раніше.

![Інтерфейс Strim](docs/screenshot.jpg)

## Швидкий старт

### 1. Завантаження

Готові збірки лежать у розділі [**Releases**](https://github.com/chesterik/irc_client/releases).

| Система | Файл |
|---|---|
| Windows 10/11 (x64) | `Strim.zip` |
| Linux x64 з графічним середовищем (Ubuntu тощо) | `Strim-linux.tar.gz` |

### 2. Запуск

**Windows**

1. Розпакуйте **весь** архів `Strim.zip` у будь-яку папку з правом запису (наприклад, «Документи»).
2. Запустіть `Strim.exe` у розпакованій папці `Strim`. Поруч із ним мають лежати папки `app` і `runtime`.

**Linux**

```bash
tar -xzf Strim-linux.tar.gz
cd Strim
./bin/Strim
```

### 3. Перше підключення

1. Форма підключення вже заповнена: `irc.libera.chat`, порт `6697`, TLS увімкнено.
2. Введіть нікнейм і натисніть «Підключитися». Пароль потрібен лише для зареєстрованого нікнейму.
3. Увійдіть у канал: `/join #назва-каналу`.
4. Список усіх команд — `/help`, довідка для однієї — `/help <команда>`.

### Де зберігаються дані

Профілі, канали, історія повідомлень і налаштування зберігаються у файлі `irc_client.db` (SQLite)
у папці, з якої запущено програму. База створюється автоматично під час першого запуску.
**Паролі в ній не зберігаються.**

## Можливості

**Підключення**

- TCP або TLS (перемикач сам змінює порт 6697 ↔ 6667);
- вхід через SASL або NickServ (`/register`, `/identify`);
- збережені профілі підключення;
- тайм-аут 10 с і до 5 спроб перепідключення з відновленням каналів.

**Спілкування**

- канали та приватні діалоги у вкладках з лічильником непрочитаних;
- `/me`, NOTICE, кольорові нікнейми, події входу та виходу;
- довгі повідомлення автоматично розбиваються на частини по словах;
- під час відкриття вкладки підвантажуються останні 200 повідомлень попередніх сесій;
- копіювання одного чи кількох повідомлень;
- експорт історії вкладки у `.txt` (UTF-8).

**Керування каналом**

- топік, режими, запрошення, kick / ban / kickban, op / voice;
- метадані каналу одним блоком (`/metadata`), інформація про користувача (`/whois`);
- вікно списку каналів сервера з пошуком;
- контекстне меню модерації в списку учасників;
- підказка рівнозначної IRC-команди після дії з меню (вмикається в «Вигляд»).

**Інтерфейс**

- світла та темна теми;
- українська та англійська мови.

## Команди та керування

### Команди

Клієнт працює з будь-яким IRC-сервером. Кожна команда перетворюється на команду протоколу IRC:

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

Локальні команди, що не надсилаються на сервер: `/help`, `/export`, `/clear`,
`/theme <light|dark>`, `/lang <uk|en>`.

### Клавіші та миша

| Дія | Результат |
|---|---|
| `Enter` | надіслати повідомлення або команду |
| `Tab` | доповнити нікнейм або команду |
| подвійний клік по учаснику | відкрити приватний діалог |
| подвійний клік у списку каналів | приєднатися до каналу |
| `Shift` / `Ctrl` + клік у стрічці | виділити кілька повідомлень |
| `Ctrl+C` або права кнопка → «Копіювати» | скопіювати виділені повідомлення |

## Архітектура

Застосунок побудовано за схемою **Model-View-Controller (MVC)**, а з IRC-сервером він взаємодіє
за архітектурою **Client-Server** через одне постійне TCP/TLS-з'єднання.

| Частина | Що до неї належить |
|---|---|
| **View** | ресурси `view`: розмітка `main-view.fxml`, теми CSS |
| **Controller** | `MainController` і допоміжні класи пакета `controller` |
| **Model** | дані `model`, сховище `repository`, логіка `service` та шари `protocol`, `operation`, `network` |

Модель не звертається до елементів інтерфейсу: про нові повідомлення та зміну стану вона сповіщає
через інтерфейс `IMessageHandler`, який реалізує контролер.

### Пакети

Базовий пакет — `ua.kpi.ircclient`:

| Пакет | Вміст |
|---|---|
| `app` | точка входу `IrcClientApp` |
| `controller` | головне вікно: контролер, панелі, команди, обробка відповідей сервера |
| `model` | дані: `Message`, `ServerProfile` |
| `repository` | SQLite: `DatabaseContext`, `ProfileStore`, `MessageHistoryStore` |
| `service` | `IrcClientService`, `IrcClientBuilder`, `IMessageHandler` |
| `network` | з'єднання (TCP, TLS), `ConnectionManager`, потік читання |
| `network.channel` | постачальники з'єднань, читачі та записувачі |
| `protocol` | розбір і обробка IRC-повідомлень |
| `operation` | команди протоколу та їх надсилання |
| `view` (ресурси) | розмітка FXML, теми CSS |

### Шаблони проєктування

| Патерн | Реалізація | Застосування |
|---|---|---|
| **Singleton** | `ConnectionManager` | єдине активне з'єднання на застосунок |
| **Builder** | `IrcClientBuilder` | покрокове створення `IrcClientService` |
| **Abstract Factory** | `IConnectionProvider`, `PlainConnectionProvider`, `TlsConnectionProvider` | узгоджений набір з'єднання, читача та записувача |
| **Template Method** | `IrcMessageProcessor` та нащадки | спільний порядок обробки рядка сервера |

## Технології

| Технологія | Роль |
|---|---|
| **Java 25** | мова та платформа (`maven.compiler.release=25`) |
| **JavaFX 25** | графічний інтерфейс (`javafx-controls`, `javafx-fxml`) |
| **Java Sockets / SSLSocket** | мережева взаємодія за протоколом IRC |
| **SQLite** | локальна база (`sqlite-jdbc 3.46.1.3`) |
| **Maven** | збірка, `javafx-maven-plugin 0.0.8` для запуску |
| **JUnit 5** | автоматичні тести |

## Збірка з вихідного коду

Потрібні JDK 25 і Maven.

| Дія | Команда |
|---|---|
| запустити застосунок | `mvn javafx:run` |
| виконати тести | `mvn test` |
| зібрати портативну версію для Windows | `.\build-exe.ps1` → `target\dist\Strim.zip` |
| зібрати портативну версію для Linux | `./build-linux.sh` → `target/Strim-linux.tar.gz` |

Тести працюють у папці `target/test-work` і не змінюють робочу базу `irc_client.db`.

## Структура проєкту

```
irc_client/
├── pom.xml
├── build-exe.ps1                  # портативна збірка для Windows
├── build-linux.sh                 # портативна збірка для Linux
├── docs/                          # скріншот, англійський README
└── src/
    ├── main/
    │   ├── java/
    │   │   ├── module-info.java
    │   │   └── ua/kpi/ircclient/
    │   │       ├── app/           # точка входу JavaFX
    │   │       ├── controller/    # головне вікно, розділене на частини (Controller)
    │   │       ├── model/         # дані: повідомлення, профіль (Model)
    │   │       ├── repository/    # SQLite-сховище
    │   │       ├── service/       # оркестратор клієнта та Builder
    │   │       ├── network/       # з'єднання та постачальники (channel)
    │   │       ├── protocol/      # IRC-повідомлення
    │   │       └── operation/     # команди протоколу
    │   └── resources/ua/kpi/ircclient/
    │       ├── view/              # main-view.fxml, теми CSS (View)
    │       └── service/           # messages_en.properties
    └── test/java/ua/kpi/ircclient/  # JUnit-тести нефункціональних вимог
        ├── FakeIrcServer.java     # тестовий IRC-сервер
        ├── controller/            # головне вікно
        ├── protocol/              # розбір і формування повідомлень
        ├── network/               # TLS
        └── service/               # робота з сервером, інтерфейс
```
