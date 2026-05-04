package com.rgunn.lunchcashflow.database

import app.cash.sqldelight.db.SqlDriver

object DatabaseMaintenance {
    /**
     * Best-effort safety DDL to keep older dev databases working as schema evolves.
     *
     * This is NOT a full migration system.
     */
    fun ensure(driver: SqlDriver) {
        // New tables added after a DB file was created won't exist.
        // For dev builds, create them if missing to avoid crashes.
        try {
            driver.execute(
                null,
                """
                CREATE TABLE IF NOT EXISTS goals (
                  id TEXT NOT NULL PRIMARY KEY,
                  goal_account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
                  funding_account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,

                  start_date TEXT NOT NULL,

                  schedule_type TEXT NOT NULL,
                  day_of_week INTEGER,
                  day_of_month INTEGER,

                  mode TEXT NOT NULL,
                  fixed_amount_cents INTEGER,
                  target_amount_cents INTEGER,
                  target_date TEXT,

                  auto_stop INTEGER NOT NULL DEFAULT 1,
                  active INTEGER NOT NULL DEFAULT 1
                );
                """.trimIndent(),
                0
            )
        } catch (_: Throwable) {
        }

        // Recurrence columns (added after initial schema in dev DBs)
        // Bills
        try { driver.execute(null, "ALTER TABLE bills ADD COLUMN schedule_type TEXT NOT NULL DEFAULT 'MONTHLY';", 0) } catch (_: Throwable) {}
        try { driver.execute(null, "ALTER TABLE bills ADD COLUMN schedule_start_date TEXT;", 0) } catch (_: Throwable) {}
        try { driver.execute(null, "ALTER TABLE bills ADD COLUMN due_day_of_week INTEGER;", 0) } catch (_: Throwable) {}

        // Income
        try { driver.execute(null, "ALTER TABLE income_events ADD COLUMN schedule_type TEXT NOT NULL DEFAULT 'MONTHLY';", 0) } catch (_: Throwable) {}
        try { driver.execute(null, "ALTER TABLE income_events ADD COLUMN schedule_start_date TEXT;", 0) } catch (_: Throwable) {}
        try { driver.execute(null, "ALTER TABLE income_events ADD COLUMN due_day_of_week INTEGER;", 0) } catch (_: Throwable) {}

        // Planned expenses (one-off future items)
        try {
            driver.execute(
                null,
                """
                CREATE TABLE IF NOT EXISTS planned_expenses (
                  id TEXT NOT NULL PRIMARY KEY,
                  account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
                  date TEXT NOT NULL,
                  description TEXT NOT NULL,
                  amount_cents INTEGER NOT NULL,
                  notes TEXT,
                  active INTEGER NOT NULL DEFAULT 1
                );
                """.trimIndent(),
                0
            )
        } catch (_: Throwable) {
        }

        try {
            driver.execute(null, "CREATE INDEX IF NOT EXISTS idx_planned_expenses_date ON planned_expenses(date);", 0)
        } catch (_: Throwable) {
        }

        try {
            driver.execute(
                null,
                """
                CREATE TABLE IF NOT EXISTS planned_income (
                  id TEXT NOT NULL PRIMARY KEY,
                  account_id TEXT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
                  date TEXT NOT NULL,
                  description TEXT NOT NULL,
                  amount_cents INTEGER NOT NULL,
                  notes TEXT,
                  active INTEGER NOT NULL DEFAULT 1
                );
                """.trimIndent(),
                0
            )
        } catch (_: Throwable) {
        }

        try {
            driver.execute(null, "CREATE INDEX IF NOT EXISTS idx_planned_income_date ON planned_income(date);", 0)
        } catch (_: Throwable) {
        }

        // Link actual transactions to scheduled bill/income occurrences
        try {
            driver.execute(
                null,
                """
                CREATE TABLE IF NOT EXISTS transaction_recurring_links (
                  id TEXT NOT NULL PRIMARY KEY,
                  transaction_id TEXT NOT NULL REFERENCES transactions(id) ON DELETE CASCADE,
                  kind TEXT NOT NULL,
                  recurring_id TEXT NOT NULL,
                  occurrence_date TEXT NOT NULL,
                  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
                  created_by TEXT NOT NULL DEFAULT 'AUTO',
                  reviewed INTEGER NOT NULL DEFAULT 0
                );
                """.trimIndent(),
                0
            )
        } catch (_: Throwable) {
        }

        // Best-effort schema evolution for older DBs
        try { driver.execute(null, "ALTER TABLE transaction_recurring_links ADD COLUMN created_by TEXT NOT NULL DEFAULT 'AUTO';", 0) } catch (_: Throwable) {}
        try { driver.execute(null, "ALTER TABLE transaction_recurring_links ADD COLUMN reviewed INTEGER NOT NULL DEFAULT 0;", 0) } catch (_: Throwable) {}

        try { driver.execute(null, "CREATE UNIQUE INDEX IF NOT EXISTS uq_trl_txn ON transaction_recurring_links(transaction_id);", 0) } catch (_: Throwable) {}
        try { driver.execute(null, "CREATE UNIQUE INDEX IF NOT EXISTS uq_trl_occ ON transaction_recurring_links(kind, recurring_id, occurrence_date);", 0) } catch (_: Throwable) {}
        try { driver.execute(null, "CREATE INDEX IF NOT EXISTS idx_trl_occurrence_date ON transaction_recurring_links(occurrence_date);", 0) } catch (_: Throwable) {}
        try { driver.execute(null, "CREATE INDEX IF NOT EXISTS idx_trl_recurring ON transaction_recurring_links(kind, recurring_id);", 0) } catch (_: Throwable) {}

        // Rules for auto-linking transactions to bills/income
        try {
            driver.execute(
                null,
                """
                CREATE TABLE IF NOT EXISTS recurring_match_rules (
                  id TEXT NOT NULL PRIMARY KEY,
                  kind TEXT NOT NULL,
                  recurring_id TEXT NOT NULL,
                  keywords_csv TEXT,
                  window_days INTEGER NOT NULL DEFAULT 3,
                  amount_tolerance_cents INTEGER NOT NULL DEFAULT 0,
                  amount_tolerance_bps INTEGER NOT NULL DEFAULT 0,
                  enabled INTEGER NOT NULL DEFAULT 1
                );
                """.trimIndent(),
                0
            )
        } catch (_: Throwable) {
        }
        try { driver.execute(null, "CREATE UNIQUE INDEX IF NOT EXISTS uq_rmr_kind_recurring ON recurring_match_rules(kind, recurring_id);", 0) } catch (_: Throwable) {}

        // Goal payment overrides
        try {
            driver.execute(
                null,
                """
                CREATE TABLE IF NOT EXISTS goal_payment_overrides (
                  goal_id TEXT NOT NULL,
                  date TEXT NOT NULL,
                  amount_cents INTEGER NOT NULL,
                  PRIMARY KEY(goal_id, date)
                );
                """.trimIndent(),
                0
            )
        } catch (_: Throwable) {
        }
        try { driver.execute(null, "CREATE INDEX IF NOT EXISTS idx_goal_payment_overrides_date ON goal_payment_overrides(date);", 0) } catch (_: Throwable) {}

        // Needed for UPSERT ... ON CONFLICT(lunchmoney_id)
        try {
            driver.execute(
                null,
                "CREATE UNIQUE INDEX IF NOT EXISTS idx_accounts_lunchmoney_id ON accounts(lunchmoney_id) WHERE lunchmoney_id IS NOT NULL;",
                0
            )
        } catch (_: Throwable) {
        }

        try {
            driver.execute(
                null,
                "CREATE UNIQUE INDEX IF NOT EXISTS idx_transactions_lunchmoney_id ON transactions(lunchmoney_id) WHERE lunchmoney_id IS NOT NULL;",
                0
            )
        } catch (_: Throwable) {
        }

        // Transaction tags (comma-separated)
        try { driver.execute(null, "ALTER TABLE transactions ADD COLUMN tags_csv TEXT;", 0) } catch (_: Throwable) {}
        try { driver.execute(null, "CREATE INDEX IF NOT EXISTS idx_transactions_tags_csv ON transactions(tags_csv);", 0) } catch (_: Throwable) {}
    }
}
