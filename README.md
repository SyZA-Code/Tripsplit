# TripSplit

TripSplit is an offline-first Android app for splitting group travel costs. Log expenses in any currency, lock the exchange rate at the moment you pay, and see exactly who owes whom, with the fewest payments needed to settle up. Everything works without a connection.

<img src="docs/screenshot.png" alt="TripSplit trip list" width="320">

## Features

- **Trips and travelers.** Create a trip, add who's coming, and log who paid for what.
- **Multi-currency.** Pay in the local currency. The rate is locked when you log the expense, so totals never shift later.
- **Balances.** See who owes whom, settled with the fewest possible payments.
- **Settle up.** Mark payments as done, and undo a payment if you mark it by mistake.
- **Offline-first.** Everything works without a connection.

## Download

Get the APK from [Releases](../../releases/latest), then open it on your phone to install. Requires Android 8.0 or newer.

## Run the sync server

```sh
./gradlew :server:run          # http://localhost:8080
```

| Env var | Default |
|---|---|
| `PORT` | `8080` |
| `DATABASE_URL` | `jdbc:h2:file:./data/tripsplit` |
| `DATABASE_USER` / `DATABASE_PASSWORD` | `sa` / empty |

To connect the app to the server, build with `-Ptripsplit.syncEnabled=true`. Debug builds talk to `http://10.0.2.2:8080/`, which is your computer as seen from the Android emulator.

To point a release build at your own server:

```sh
./gradlew :app:assembleRelease -Ptripsplit.syncEnabled=true -Ptripsplit.apiBaseUrl=https://your-server.example/
```

Release builds only allow HTTPS.

## Build from source

Requirements: JDK 17 and the Android SDK.

```sh
./gradlew test                 # unit tests (domain, app, server)
./gradlew :app:assembleDebug   # app/build/outputs/apk/debug/
```

## How sync works

- Every change is saved locally first and marked *pending*.
- WorkManager pushes pending changes whenever the device is online. It also pulls on app open and every 15 minutes.
- Conflicts are resolved by **last write wins**: the edit with the newest timestamp is kept. Deletes are synced as tombstones.
- Each pull downloads only what changed since the last one.

## Project layout

| Module | What's inside |
|---|---|
| `app` | Android app: Jetpack Compose, Hilt, Room, Retrofit, WorkManager |
| `domain` | Pure Kotlin: split math, currency conversion, settle-up planner |
| `sync-api` | Data classes shared by the app and the server |
| `server` | Ktor REST backend with its own database |

## Credits

The app uses the [Inter](https://rsms.me/inter/) font, licensed under the SIL Open Font License.
