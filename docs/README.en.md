<h1 align="center">Strim - IRC client</h1>

<p align="center">
  <img src="https://img.shields.io/badge/Java-25-f89820?logo=openjdk&logoColor=white" alt="Java">
  <img src="https://img.shields.io/badge/JavaFX-25-58a6ff" alt="JavaFX">
  <img src="https://img.shields.io/badge/Maven-build-C71A36?logo=apachemaven&logoColor=white" alt="Apache Maven">
  <img src="https://img.shields.io/badge/SQLite-3.46.1-003B57?logo=sqlite&logoColor=white" alt="SQLite">
</p>

<p align="center"><a href="../README.md">Українська</a> · <b>English</b></p>

Strim is a desktop client for IRC chats. The user enters a server address and port, connects
with or without TLS encryption, talks in channels and private conversations, and manages channels
with commands or the mouse. The client works directly with the IRC protocol over TCP/TLS sockets
and keeps the message history locally, so earlier conversations are still visible after a restart.

![Strim interface](screenshot.jpg)

## Quick start

### 1. Download

Ready-made builds are available on the [**Releases**](https://github.com/chesterik/irc_client/releases) page.

| System | File |
|---|---|
| Windows 10/11 (x64) | `Strim.zip` |
| Linux x64 with a desktop environment (Ubuntu, etc.) | `Strim-linux.tar.gz` |

### 2. Run

**Windows**

1. Extract the **whole** `Strim.zip` archive into any folder you can write to (for example, "Documents").
2. Run `Strim.exe` in the extracted `Strim` folder. The `app` and `runtime` folders must be next to it.

**Linux**

```bash
tar -xzf Strim-linux.tar.gz
cd Strim
./bin/Strim
```

### 3. First connection

1. The connection form is already filled in: `irc.libera.chat`, port `6697`, TLS enabled.
2. Enter a nickname and click "Connect". A password is needed only for a registered nickname.
3. Join a channel: `/join #channel-name`.
4. List all commands with `/help`, or get help for one with `/help <command>`.

The interface language can be switched to English in the menu or with `/lang en`.

### Where data is stored

Profiles, channels, message history and settings are stored in the `irc_client.db` file (SQLite)
in the folder the program was started from. The database is created automatically on first launch.
**Passwords are never stored in it.**

## Features

**Connection**

- TCP or TLS (the switch changes the port 6697 ↔ 6667 automatically);
- login via SASL or NickServ (`/register`, `/identify`);
- saved connection profiles;
- 10 s timeout and up to 5 reconnection attempts that restore joined channels.

**Chatting**

- channels and private conversations in tabs with unread counters;
- `/me`, NOTICE, coloured nicknames, join and leave events;
- long messages are split into parts at word boundaries;
- opening a tab loads the last 200 messages from previous sessions;
- copying one or several messages;
- exporting a tab's history to `.txt` (UTF-8).

**Channel management**

- topic, modes, invitations, kick / ban / kickban, op / voice;
- channel metadata in one block (`/metadata`), user information (`/whois`);
- a window with the server's channel list and search;
- a moderation context menu in the member list;
- a hint with the equivalent IRC command after a menu action (enabled in "View").

**Interface**

- light and dark themes;
- Ukrainian and English languages.

## Commands and controls

### Commands

The client works with any IRC server. Every command is turned into an IRC protocol command:

| Client command | IRC protocol | Purpose |
|---|---|---|
| `/server <address> [port\|+port]` | `NICK`, `USER` | connect |
| `/register`, `/identify` | `PRIVMSG NickServ` | registration and login |
| `/nick` | `NICK` | change nickname |
| `/join`, `/part`, `/close` | `JOIN`, `PART` | join or leave a channel |
| `/msg`, `/query`, `/me`, `/notice` | `PRIVMSG`, `NOTICE` | messages |
| `/list` | `LIST` | channel list |
| `/topic`, `/names`, `/metadata`, `/whois` | `TOPIC`, `NAMES`, `MODE`, `WHOIS` | information |
| `/invite`, `/kick`, `/ban`, `/unban`, `/kickban` | `INVITE`, `KICK`, `MODE ±b` | moderation |
| `/op`, `/deop`, `/voice`, `/devoice`, `/mode` | `MODE` | privileges and modes |
| `/away`, `/raw`, `/quit` | `AWAY`, raw line, `QUIT` | other |

Local commands that are not sent to the server: `/help`, `/export`, `/clear`,
`/theme <light|dark>`, `/lang <uk|en>`.

### Keyboard and mouse

| Action | Result |
|---|---|
| `Enter` | send a message or command |
| `Tab` | complete a nickname or command |
| double-click a member | open a private conversation |
| double-click in the channel list | join the channel |
| `Shift` / `Ctrl` + click in the chat | select several messages |
| `Ctrl+C` or right-click → "Copy" | copy the selected messages |

## Architecture

The application follows the **Model-View-Controller (MVC)** pattern and talks to the IRC server
using the **Client-Server** architecture over a single persistent TCP/TLS connection.

| Part | What belongs to it |
|---|---|
| **View** | `view` resources: `main-view.fxml` layout, CSS themes |
| **Controller** | `MainController` and helper classes of the `controller` package |
| **Model** | `model` data, `repository` storage, `service` logic and the `protocol`, `operation`, `network` layers |

The model never touches interface elements: it reports new messages and state changes through
the `IMessageHandler` interface, which the controller implements.

### Packages

Base package — `ua.kpi.ircclient`:

| Package | Contents |
|---|---|
| `app` | entry point `IrcClientApp` |
| `controller` | main window: controller, panels, commands, server reply handling |
| `model` | data: `Message`, `ServerProfile` |
| `repository` | SQLite: `DatabaseContext`, `ProfileStore`, `MessageHistoryStore` |
| `service` | `IrcClientService`, `IrcClientBuilder`, `IMessageHandler` |
| `network` | connections (TCP, TLS), `ConnectionManager`, reader thread |
| `network.channel` | connection providers, readers and writers |
| `protocol` | parsing and handling of IRC messages |
| `operation` | protocol commands and sending them |
| `view` (resources) | FXML layout, CSS themes |

### Design patterns

| Pattern | Implementation | Purpose |
|---|---|---|
| **Singleton** | `ConnectionManager` | a single active connection per application |
| **Builder** | `IrcClientBuilder` | step-by-step creation of `IrcClientService` |
| **Abstract Factory** | `IConnectionProvider`, `PlainConnectionProvider`, `TlsConnectionProvider` | a matching set of connection, reader and writer |
| **Template Method** | `IrcMessageProcessor` and subclasses | a common order for processing a server line |

## Technologies

| Technology | Role |
|---|---|
| **Java 25** | language and platform (`maven.compiler.release=25`) |
| **JavaFX 25** | graphical interface (`javafx-controls`, `javafx-fxml`) |
| **Java Sockets / SSLSocket** | network communication over the IRC protocol |
| **SQLite** | local database (`sqlite-jdbc 3.46.1.3`) |
| **Maven** | build, `javafx-maven-plugin 0.0.8` for running |
| **JUnit 5** | automated tests |

## Building from source

JDK 25 and Maven are required.

| Action | Command |
|---|---|
| run the application | `mvn javafx:run` |
| run the tests | `mvn test` |
| build the portable Windows version | `.\build-exe.ps1` → `target\dist\Strim.zip` |
| build the portable Linux version | `./build-linux.sh` → `target/Strim-linux.tar.gz` |

The tests run in the `target/test-work` folder and do not modify the working `irc_client.db` database.

## Project structure

```
irc_client/
├── pom.xml
├── build-exe.ps1                  # portable Windows build
├── build-linux.sh                 # portable Linux build
├── docs/                          # screenshot, English README
└── src/
    ├── main/
    │   ├── java/
    │   │   ├── module-info.java
    │   │   └── ua/kpi/ircclient/
    │   │       ├── app/           # JavaFX entry point
    │   │       ├── controller/    # main window split into parts (Controller)
    │   │       ├── model/         # data: message, profile (Model)
    │   │       ├── repository/    # SQLite storage
    │   │       ├── service/       # client orchestrator and Builder
    │   │       ├── network/       # connections and providers (channel)
    │   │       ├── protocol/      # IRC messages
    │   │       └── operation/     # protocol commands
    │   └── resources/ua/kpi/ircclient/
    │       ├── view/              # main-view.fxml, CSS themes (View)
    │       └── service/           # messages_en.properties
    └── test/java/ua/kpi/ircclient/  # JUnit tests for non-functional requirements
        ├── FakeIrcServer.java     # test IRC server
        ├── controller/            # main window
        ├── protocol/              # parsing and building messages
        ├── network/               # TLS
        └── service/               # server interaction, interface
```
