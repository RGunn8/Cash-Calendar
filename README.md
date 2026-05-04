# LunchCashFlow (Kotlin Multiplatform)

LunchCashFlow is a **Compose Multiplatform** app (Android / Desktop / iOS) for tracking cashflow, forecasting balances, and planning recurring bills/income.

This project is a personal finance tool and is **not affiliated with Lunch Money**.

## Features

- **Calendar**
  - Actuals vs Forecast mode (Forecast is **future-only**; today/past uses actuals)
  - 3‑day mobile calendar + expandable inline day detail
  - Agenda view on mobile with expandable inline day detail
  - Desktop month / 7 / 14-day views
- **Activity**
  - Transactions list and detail
  - Manual link/unlink of Lunch Money transactions ↔ scheduled bill/income occurrences (prevents double-counting)
  - Bulk transaction import (paste CSV; Desktop also supports file import)
- **Planning**
  - Bills, Income schedules, Planned items, Goals
  - What‑if scenarios
- **Cross-device sync (v1)**
  - Supabase snapshot sync (last-write-wins)
  - Email OTP code auth (no magic links)
  - Automatic background push/pull while the app runs

## Tech stack

- Kotlin Multiplatform (KMP)
- Compose Multiplatform (Material 2)
- SQLDelight
- Ktor
- Koin
- Supabase (Auth + PostgREST)

## Project structure (high level)

- `shared/` — shared UI + domain logic + sync
- `database/` — SQLDelight schema + generated DB interfaces
- `network/` — network clients (Supabase)
- `androidApp/` — Android launcher
- `desktopApp/` — Desktop launcher
- `iosApp/` — iOS SwiftUI wrapper + Kotlin framework build phase

## Running

### Desktop

1. Ensure a Java runtime is available.
   - If you have Android Studio installed, you can use its bundled JBR:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
```

2. Run:

```bash
./gradlew :desktopApp:run
```

Note: `:desktopApp:run` stays active while the app window is open.

### Android

```bash
./gradlew :androidApp:assembleDebug
```

(or open the project in Android Studio and run the Android configuration)

### iOS (Simulator)

- Open `iosApp/iosApp.xcodeproj` in Xcode
- Select an iOS Simulator target
- Run

The Xcode project has a “Compile Kotlin” Run Script phase that invokes Gradle to build and embed the shared framework.

## Bulk transaction import

The bulk import expects CSV with a header row and **separate Debit/Credit columns**.

- Debit values are imported as **negative** amounts
- Credit values are imported as **positive** amounts
- If both are blank/zero the row is skipped

Desktop supports loading a CSV from disk. On mobile, paste import works everywhere.

## Supabase sync + RLS (important)

The app uses the **anon key** on the client. You must enforce Row Level Security (RLS) correctly.

Expected table:

```sql
create table if not exists public.user_state (
  user_id uuid primary key,
  version bigint not null default 0,
  state_json jsonb not null,
  updated_at timestamptz not null default now()
);
```

Enable & force RLS:

```sql
alter table public.user_state enable row level security;
alter table public.user_state force row level security;
```

Policies (each user can only access their own row):

```sql
drop policy if exists "user_state_select_own" on public.user_state;
drop policy if exists "user_state_insert_own" on public.user_state;
drop policy if exists "user_state_update_own" on public.user_state;
drop policy if exists "user_state_delete_own" on public.user_state;

create policy "user_state_select_own"
on public.user_state
for select
to authenticated
using (auth.uid() = user_id);

create policy "user_state_insert_own"
on public.user_state
for insert
to authenticated
with check (auth.uid() = user_id);

create policy "user_state_update_own"
on public.user_state
for update
to authenticated
using (auth.uid() = user_id)
with check (auth.uid() = user_id);

create policy "user_state_delete_own"
on public.user_state
for delete
to authenticated
using (auth.uid() = user_id);
```

## Notes

- This repo includes an embedded Supabase **anon** key. That is expected for client apps. Do **not** include a Supabase service key.
- Lunch Money sync requires a user-provided API token (Settings).

## License

Apache 2.0 (see `LICENSE.txt`).
