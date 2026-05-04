package com.rgunn.lunchcashflow.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.rgunn.lunchcashflow.db.LunchCashFlowDatabase
import com.rgunn.lunchcashflow.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

data class BulkManualTransactionRow(
    val dateIso: String,
    val amountCents: Long,
    val payee: String?,
    val notes: String?,
)

internal class LocalRepositoryTransactions(private val db: LunchCashFlowDatabase) {
    // region Transactions
    fun observeTransactionsInRange(
        startDateIso: String,
        endDateIso: String,
        accountId: String?,
    ): Flow<List<Transaction>> {
        val q = if (accountId == null) {
            db.lunchcashflowQueries.selectTransactionsInRangeAllAccounts(startDateIso, endDateIso)
        } else {
            db.lunchcashflowQueries.selectTransactionsInRange(startDateIso, endDateIso, accountId)
        }
    
        return q.asFlow().mapToList(Dispatchers.Default).map { rows ->
            rows.map { r ->
                Transaction(
                    id = r.id,
                    accountId = r.account_id,
                    dateIso = r.date,
                    amountCents = r.amount_cents,
                    payee = r.payee,
                    notes = r.notes,
                    tags = Tags.parse(r.tags_csv),
                    source = r.source,
                    lunchMoneyId = r.lunchmoney_id,
                )
            }
        }
    }
    
    fun observeRecentTransactions(accountId: String?, limit: Long): Flow<List<Transaction>> {
        val q = if (accountId == null) {
            db.lunchcashflowQueries.selectRecentTransactionsAllAccounts(limit)
        } else {
            db.lunchcashflowQueries.selectRecentTransactionsByAccount(accountId, limit)
        }
    
        return q.asFlow().mapToList(Dispatchers.Default).map { rows ->
            rows.map { r ->
                Transaction(
                    id = r.id,
                    accountId = r.account_id,
                    dateIso = r.date,
                    amountCents = r.amount_cents,
                    payee = r.payee,
                    notes = r.notes,
                    tags = Tags.parse(r.tags_csv),
                    source = r.source,
                    lunchMoneyId = r.lunchmoney_id,
                )
            }
        }
    }
    
    suspend fun addManualTransaction(
        accountId: String,
        dateIso: String,
        amountCents: Long,
        payee: String?,
        notes: String?,
    ) {
        val txnId = Ids.newId("txn")
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.insertTransaction(
                id = txnId,
                account_id = accountId,
                date = dateIso,
                amount_cents = amountCents,
                payee = payee,
                notes = notes,
                tags_csv = null,
                source = "MANUAL",
                lunchmoney_id = null,
            )
        }

        // Best-effort: auto-link actuals to scheduled occurrences to avoid double-counting in projections.
        runCatching { autoLinkTransactionToSchedule(txnId) }
    }

    /**
     * Bulk insert for manual transactions.
     *
     * - Uses a DB transaction for speed.
     * - Optional simple dedupe against existing transactions in the same date range for the account.
     */
    suspend fun addManualTransactionsBulk(
        accountId: String,
        rows: List<BulkManualTransactionRow>,
        skipDuplicates: Boolean,
    ): Int {
        if (rows.isEmpty()) return 0

        return withContext(Dispatchers.Default) {
            val dateMin = rows.minOf { it.dateIso }
            val dateMax = rows.maxOf { it.dateIso }

            val existingKeys: Set<String> = if (skipDuplicates) {
                db.lunchcashflowQueries.selectTransactionsInRange(dateMin, dateMax, accountId)
                    .executeAsList()
                    .map { r ->
                        val payee = r.payee?.trim().orEmpty()
                        "${r.date}|${r.amount_cents}|$payee"
                    }
                    .toSet()
            } else {
                emptySet()
            }

            var inserted = 0
            val newIds = ArrayList<String>(rows.size)

            db.lunchcashflowQueries.transaction {
                for (row in rows) {
                    val payeeNorm = row.payee?.trim().orEmpty()
                    val key = "${row.dateIso}|${row.amountCents}|$payeeNorm"
                    if (skipDuplicates && key in existingKeys) continue

                    val txnId = Ids.newId("txn")
                    db.lunchcashflowQueries.insertTransaction(
                        id = txnId,
                        account_id = accountId,
                        date = row.dateIso,
                        amount_cents = row.amountCents,
                        payee = row.payee,
                        notes = row.notes,
                        tags_csv = null,
                        source = "MANUAL",
                        lunchmoney_id = null,
                    )
                    newIds += txnId
                    inserted++
                }
            }

            // Auto-link after insert (best-effort). Keep outside transaction.
            newIds.forEach { id ->
                runCatching { autoLinkTransactionToSchedule(id) }
            }

            inserted
        }
    }
    
    suspend fun addTransfer(
        fromAccountId: String,
        fromAccountName: String,
        toAccountId: String,
        toAccountName: String,
        dateIso: String,
        amountCentsAbs: Long,
        notes: String?,
    ) {
        if (fromAccountId == toAccountId) return
        val abs = kotlin.math.abs(amountCentsAbs)
        val outId = Ids.newId("txn")
        val inId = Ids.newId("txn")

        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.transaction {
                db.lunchcashflowQueries.insertTransaction(
                    id = outId,
                    account_id = fromAccountId,
                    date = dateIso,
                    amount_cents = -abs,
                    payee = "Transfer to $toAccountName",
                    notes = notes,
                    tags_csv = null,
                    source = "MANUAL",
                    lunchmoney_id = null,
                )
                db.lunchcashflowQueries.insertTransaction(
                    id = inId,
                    account_id = toAccountId,
                    date = dateIso,
                    amount_cents = abs,
                    payee = "Transfer from $fromAccountName",
                    notes = notes,
                    tags_csv = null,
                    source = "MANUAL",
                    lunchmoney_id = null,
                )
            }
        }

        runCatching { autoLinkTransactionToSchedule(outId) }
        runCatching { autoLinkTransactionToSchedule(inId) }
    }

    suspend fun updateTransaction(transaction: Transaction) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.updateTransaction(
                account_id = transaction.accountId,
                date = transaction.dateIso,
                amount_cents = transaction.amountCents,
                payee = transaction.payee,
                notes = transaction.notes,
                tags_csv = Tags.toCsv(transaction.tags),
                id = transaction.id,
            )
        }
    }
    
    suspend fun getTransactionById(id: String): Transaction? {
        return withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.selectTransactionById(id).executeAsOneOrNull()?.let { r ->
                Transaction(
                    id = r.id,
                    accountId = r.account_id,
                    dateIso = r.date,
                    amountCents = r.amount_cents,
                    payee = r.payee,
                    notes = r.notes,
                    tags = Tags.parse(r.tags_csv),
                    source = r.source,
                    lunchMoneyId = r.lunchmoney_id,
                )
            }
        }
    }
    
    
    suspend fun upsertLunchMoneyTransaction(
        lunchMoneyTransactionId: String,
        accountId: String,
        dateIso: String,
        amountCents: Long,
        payee: String?,
        notes: String?,
    ) {
        val txnId = withContext(Dispatchers.Default) {
            val existing = db.lunchcashflowQueries.selectTransactionByLunchmoneyId(lunchMoneyTransactionId).executeAsOneOrNull()
            if (existing != null) {
                db.lunchcashflowQueries.updateLunchMoneyTransactionById(
                    account_id = accountId,
                    date = dateIso,
                    amount_cents = amountCents,
                    payee = payee,
                    notes = notes,
                    lunchmoney_id = lunchMoneyTransactionId,
                    id = existing.id,
                )
                existing.id
            } else {
                val newId = "lm_txn_$lunchMoneyTransactionId"
                db.lunchcashflowQueries.insertTransaction(
                    id = newId,
                    account_id = accountId,
                    date = dateIso,
                    amount_cents = amountCents,
                    payee = payee,
                    notes = notes,
                    tags_csv = null,
                    source = "LUNCHMONEY",
                    lunchmoney_id = lunchMoneyTransactionId,
                )
                newId
            }
        }
    
        // Best-effort: auto-link actuals to scheduled occurrences to avoid double-counting in projections.
        runCatching { autoLinkTransactionToSchedule(txnId) }
    }
    
    // endregion

    // region Transaction ↔ Schedule links
    fun observeTransactionRecurringLinksInRange(startDateIso: String, endDateIso: String): Flow<List<TransactionRecurringLink>> {
        return db.lunchcashflowQueries.selectTransactionRecurringLinksInRange(startDateIso, endDateIso)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    TransactionRecurringLink(
                        id = r.id,
                        transactionId = r.transaction_id,
                        kind = RecurringLinkKind.valueOf(r.kind),
                        recurringId = r.recurring_id,
                        occurrenceDateIso = r.occurrence_date,
                    )
                }
            }
    }
    
    fun observeRecurringMatchRules(): Flow<List<RecurringMatchRule>> {
        return db.lunchcashflowQueries.selectAllRecurringMatchRules()
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows ->
                rows.map { r ->
                    RecurringMatchRule(
                        id = r.id,
                        kind = RecurringLinkKind.valueOf(r.kind),
                        recurringId = r.recurring_id,
                        keywordsCsv = r.keywords_csv,
                        windowDays = r.window_days.toInt(),
                        amountToleranceCents = r.amount_tolerance_cents,
                        amountToleranceBps = r.amount_tolerance_bps.toInt(),
                        enabled = r.enabled != 0L,
                    )
                }
            }
    }
    
    suspend fun upsertRecurringMatchRule(
        kind: RecurringLinkKind,
        recurringId: String,
        keywordsCsv: String?,
        windowDays: Int,
        amountToleranceCents: Long,
        amountToleranceBps: Int,
        enabled: Boolean,
    ) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.upsertRecurringMatchRule(
                id = Ids.newId("rmr"),
                kind = kind.name,
                recurring_id = recurringId,
                keywords_csv = keywordsCsv?.trim()?.takeIf { it.isNotBlank() },
                window_days = windowDays.toLong().coerceIn(0, 14),
                amount_tolerance_cents = amountToleranceCents.coerceAtLeast(0L),
                amount_tolerance_bps = amountToleranceBps.coerceIn(0, 5000).toLong(),
                enabled = if (enabled) 1L else 0L,
            )
        }
    }
    
    suspend fun deleteRecurringMatchRule(kind: RecurringLinkKind, recurringId: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.deleteRecurringMatchRule(kind.name, recurringId)
        }
    }
    
    suspend fun deleteTransactionRecurringLinkByTransactionId(transactionId: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.deleteTransactionRecurringLinkByTransactionId(transactionId)
        }
    }
    
    suspend fun getTransactionRecurringLinkByTransactionId(transactionId: String): TransactionRecurringLink? {
        return withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.selectTransactionRecurringLinkByTransactionId(transactionId)
                .executeAsOneOrNull()
                ?.let { r ->
                    TransactionRecurringLink(
                        id = r.id,
                        transactionId = r.transaction_id,
                        kind = RecurringLinkKind.valueOf(r.kind),
                        recurringId = r.recurring_id,
                        occurrenceDateIso = r.occurrence_date,
                    )
                }
        }
    }
    
    suspend fun getBillNameById(id: String): String? {
        return withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.selectBillById(id).executeAsOneOrNull()?.name
        }
    }
    
    suspend fun getIncomeNameById(id: String): String? {
        return withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.selectIncomeById(id).executeAsOneOrNull()?.name
        }
    }
    
    suspend fun suggestRecurringLinksForTransaction(transactionId: String): List<RecurringLinkSuggestion> {
        return withContext(Dispatchers.Default) {
            val txn = db.lunchcashflowQueries.selectTransactionById(transactionId).executeAsOneOrNull() ?: return@withContext emptyList()
            val txnDate = runCatching { LocalDate.parse(txn.date) }.getOrNull() ?: return@withContext emptyList()
            val amount = txn.amount_cents
            if (amount == 0L) return@withContext emptyList()
    
            val maxWindowDays = 7
            val start = txnDate.plus(-maxWindowDays, DateTimeUnit.DAY)
            val end = txnDate.plus(maxWindowDays, DateTimeUnit.DAY)
            val startIso = start.toString()
            val endIso = end.toString()
    
            fun sundayIndex(dow: DayOfWeek): Int = when (dow) {
                DayOfWeek.SUNDAY -> 0
                DayOfWeek.MONDAY -> 1
                DayOfWeek.TUESDAY -> 2
                DayOfWeek.WEDNESDAY -> 3
                DayOfWeek.THURSDAY -> 4
                DayOfWeek.FRIDAY -> 5
                DayOfWeek.SATURDAY -> 6
                else -> 0
            }
    
            fun isLeapYear(year: Int): Boolean {
                return (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
            }
    
            fun daysInMonth(year: Int, monthNumber: Int): Int {
                return when (monthNumber) {
                    1, 3, 5, 7, 8, 10, 12 -> 31
                    4, 6, 9, 11 -> 30
                    2 -> if (isLeapYear(year)) 29 else 28
                    else -> 30
                }
            }
    
            fun dueDateFor(dayOfMonth: Int, year: Int, monthNumber: Int): LocalDate {
                val lastDay = daysInMonth(year, monthNumber)
                val dom = dayOfMonth.coerceIn(1, lastDay)
                val month = kotlinx.datetime.Month.entries[monthNumber - 1]
                return LocalDate(year, month, dom)
            }
    
            fun occursOn(
                scheduleType: ScheduleType,
                scheduleStartDateIso: String?,
                dueDayOfWeek: Int?,
                dueDayOfMonth: Int,
                date: LocalDate,
            ): Boolean {
                return when (scheduleType) {
                    ScheduleType.MONTHLY -> {
                        val startAnchor = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                        val due = dueDateFor(dueDayOfMonth, date.year, date.monthNumber)
                        due == date && (startAnchor == null || date >= startAnchor)
                    }
    
                    ScheduleType.BIMONTHLY -> {
                        val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
                        if (date < base) return false
                        val baseIdx = base.year * 12 + (base.monthNumber - 1)
                        val curIdx = date.year * 12 + (date.monthNumber - 1)
                        val diffMonths = curIdx - baseIdx
                        if (diffMonths < 0 || diffMonths % 2 != 0) return false
                        dueDateFor(dueDayOfMonth, date.year, date.monthNumber) == date
                    }
    
                    ScheduleType.YEARLY -> {
                        val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
                        if (date < base) return false
                        if (date.monthNumber != base.monthNumber) return false
                        dueDateFor(dueDayOfMonth, date.year, base.monthNumber) == date
                    }
    
                    ScheduleType.WEEKLY -> {
                        val dow = dueDayOfWeek
                            ?: scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.dayOfWeek?.let(::sundayIndex)
                            ?: 0
                        val startAnchor = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                        sundayIndex(date.dayOfWeek) == dow && (startAnchor == null || date >= startAnchor)
                    }
    
                    ScheduleType.BIWEEKLY -> {
                        val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
                        val dow = dueDayOfWeek ?: base.dayOfWeek.let(::sundayIndex)
                        if (date < base) return false
                        if (sundayIndex(date.dayOfWeek) != dow) return false
                        val diff = date.toEpochDays() - base.toEpochDays()
                        diff % 14 == 0
                    }
                }
            }
    
            fun normalize(s: String): String {
                return s.lowercase().map { ch -> if (ch.isLetterOrDigit()) ch else ' ' }.joinToString("")
                    .split(' ')
                    .filter { it.length >= 3 }
                    .joinToString(" ")
            }
    
            fun nameMatches(recurringName: String, payee: String?): Boolean {
                val p = payee?.trim().orEmpty()
                if (p.isBlank()) return false
                val a = normalize(recurringName)
                val b = normalize(p)
                if (a.isBlank() || b.isBlank()) return false
                return a.contains(b) || b.contains(a)
            }
    
            fun keywordsMatch(keywords: List<String>, payee: String?): Boolean {
                val p = normalize(payee?.trim().orEmpty())
                if (p.isBlank()) return false
                return keywords.any { kw ->
                    val n = normalize(kw)
                    n.isNotBlank() && p.contains(n)
                }
            }
    
            fun toleranceFor(expectedCents: Long, tolCents: Long, tolBps: Int): Long {
                val pct = (kotlin.math.abs(expectedCents) * tolBps.toLong()) / 10_000L
                return maxOf(tolCents.coerceAtLeast(0L), pct)
            }
    
            data class RuleConfig(
                val windowDays: Int,
                val tolCents: Long,
                val tolBps: Int,
                val keywords: List<String>,
                val enabled: Boolean,
            )
    
            fun ruleFor(kind: RecurringLinkKind, recurringId: String, fallbackName: String): RuleConfig {
                val r = db.lunchcashflowQueries.selectRecurringMatchRule(kind.name, recurringId).executeAsOneOrNull()
                if (r == null) {
                    return RuleConfig(
                        windowDays = 3,
                        tolCents = 0L,
                        tolBps = 0,
                        keywords = listOf(fallbackName),
                        enabled = true,
                    )
                }
    
                return RuleConfig(
                    windowDays = r.window_days.toInt().coerceIn(0, maxWindowDays),
                    tolCents = r.amount_tolerance_cents,
                    tolBps = r.amount_tolerance_bps.toInt(),
                    keywords = r.keywords_csv?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty().ifEmpty { listOf(fallbackName) },
                    enabled = r.enabled != 0L,
                )
            }
    
            // Candidate dates in the window
            val candidateDates = buildList<LocalDate> {
                var d = start
                while (d <= end) {
                    add(d)
                    d = d.plus(1, DateTimeUnit.DAY)
                    if (size > (maxWindowDays * 2 + 3)) break
                }
            }
    
            val payee = txn.payee
            val absAmount = kotlin.math.abs(amount)
    
            val suggestions = mutableListOf<RecurringLinkSuggestion>()
    
            if (amount < 0L) {
                val bills = db.lunchcashflowQueries.selectBillsByAccount(txn.account_id).executeAsList().map { r ->
                    Bill(
                        id = r.id,
                        accountId = r.account_id,
                        name = r.name,
                        amountType = AmountType.valueOf(r.amount_type),
                        defaultAmountCents = r.default_amount_cents,
                        scheduleType = ScheduleType.valueOf(r.schedule_type),
                        scheduleStartDateIso = r.schedule_start_date,
                        dueDayOfWeek = r.due_day_of_week?.toInt(),
                        dueDayOfMonth = r.due_day_of_month.toInt(),
                        active = r.active != 0L,
                    )
                }.filter { it.active }
    
                val overrides = db.lunchcashflowQueries.selectBillOverridesInRange(startIso, endIso).executeAsList()
                    .associate { (it.bill_id to it.date) to it.amount_cents }
    
                for (b in bills) {
                    val rule = ruleFor(RecurringLinkKind.BILL, b.id, b.name)
                    if (!rule.enabled) continue
    
                    for (d in candidateDates) {
                        val dayDiff = kotlin.math.abs(d.toEpochDays() - txnDate.toEpochDays())
                        if (dayDiff > rule.windowDays) continue
                        if (!occursOn(b.scheduleType, b.scheduleStartDateIso, b.dueDayOfWeek, b.dueDayOfMonth, d)) continue
    
                        val key = b.id to d.toString()
                        val expected = overrides[key] ?: b.defaultAmountCents
                        val tol = toleranceFor(expected, rule.tolCents, rule.tolBps)
                        val diff = kotlin.math.abs(kotlin.math.abs(expected) - absAmount)
    
                        val amountScore = when {
                            diff == 0L -> 4
                            diff <= tol -> 2
                            else -> 0
                        }

                        val dayScore = when (dayDiff) {
                            0 -> 3
                            1 -> 2
                            2, 3 -> 1
                            else -> 0
                        }

                        val payeeScore = when {
                            keywordsMatch(rule.keywords, payee) -> 5
                            nameMatches(b.name, payee) -> 3
                            else -> 0
                        }

                        // For suggestions (manual linking), keep candidates even if the amount doesn't match.
                        // Avoid flooding the list by requiring at least one weak signal.
                        val include = amountScore > 0 || payeeScore > 0 || dayDiff <= 3
                        if (!include) continue
    
                        val score = dayScore + payeeScore + amountScore
    
                        suggestions += RecurringLinkSuggestion(
                            kind = RecurringLinkKind.BILL,
                            recurringId = b.id,
                            recurringName = b.name,
                            occurrenceDateIso = d.toString(),
                            score = score,
                            dayDiff = dayDiff,
                            expectedAmountCentsAbs = kotlin.math.abs(expected),
                        )
                    }
                }
            } else {
                val income = db.lunchcashflowQueries.selectIncomeByAccount(txn.account_id).executeAsList().map { r ->
                    IncomeEvent(
                        id = r.id,
                        accountId = r.account_id,
                        name = r.name,
                        amountType = AmountType.valueOf(r.amount_type),
                        defaultAmountCents = r.default_amount_cents,
                        scheduleType = ScheduleType.valueOf(r.schedule_type),
                        scheduleStartDateIso = r.schedule_start_date,
                        dueDayOfWeek = r.due_day_of_week?.toInt(),
                        dueDayOfMonth = r.due_day_of_month.toInt(),
                        active = r.active != 0L,
                    )
                }.filter { it.active }
    
                val overrides = db.lunchcashflowQueries.selectIncomeOverridesInRange(startIso, endIso).executeAsList()
                    .associate { (it.income_id to it.date) to it.amount_cents }
    
                for (inc in income) {
                    val rule = ruleFor(RecurringLinkKind.INCOME, inc.id, inc.name)
                    if (!rule.enabled) continue
    
                    for (d in candidateDates) {
                        val dayDiff = kotlin.math.abs(d.toEpochDays() - txnDate.toEpochDays())
                        if (dayDiff > rule.windowDays) continue
                        if (!occursOn(inc.scheduleType, inc.scheduleStartDateIso, inc.dueDayOfWeek, inc.dueDayOfMonth, d)) continue
    
                        val key = inc.id to d.toString()
                        val expected = overrides[key] ?: inc.defaultAmountCents
                        val tol = toleranceFor(expected, rule.tolCents, rule.tolBps)
                        val diff = kotlin.math.abs(kotlin.math.abs(expected) - absAmount)
    
                        val amountScore = when {
                            diff == 0L -> 4
                            diff <= tol -> 2
                            else -> 0
                        }

                        val dayScore = when (dayDiff) {
                            0 -> 3
                            1 -> 2
                            2, 3 -> 1
                            else -> 0
                        }

                        val payeeScore = when {
                            keywordsMatch(rule.keywords, payee) -> 5
                            nameMatches(inc.name, payee) -> 3
                            else -> 0
                        }

                        val include = amountScore > 0 || payeeScore > 0 || dayDiff <= 3
                        if (!include) continue
    
                        val score = dayScore + payeeScore + amountScore
    
                        suggestions += RecurringLinkSuggestion(
                            kind = RecurringLinkKind.INCOME,
                            recurringId = inc.id,
                            recurringName = inc.name,
                            occurrenceDateIso = d.toString(),
                            score = score,
                            dayDiff = dayDiff,
                            expectedAmountCentsAbs = kotlin.math.abs(expected),
                        )
                    }
                }
            }
    
            suggestions
                .sortedWith(compareByDescending<RecurringLinkSuggestion> { it.score }
                    .thenBy { it.dayDiff }
                    .thenBy { it.recurringName.lowercase() }
                    .thenBy { it.occurrenceDateIso }
                )
                .take(20)
        }
    }
    
    suspend fun markTransactionRecurringLinkReviewed(transactionId: String) {
        withContext(Dispatchers.Default) {
            db.lunchcashflowQueries.markTransactionRecurringLinkReviewed(transactionId)
        }
    }
    
    suspend fun linkTransactionToRecurringOccurrence(
        transactionId: String,
        kind: RecurringLinkKind,
        recurringId: String,
        occurrenceDateIso: String,
        createdBy: String = "MANUAL",
        reviewed: Boolean = true,
    ) {
        withContext(Dispatchers.Default) {
            // One link per transaction.
            db.lunchcashflowQueries.deleteTransactionRecurringLinkByTransactionId(transactionId)
            db.lunchcashflowQueries.insertTransactionRecurringLinkWithMeta(
                id = Ids.newId("trl"),
                transaction_id = transactionId,
                kind = kind.name,
                recurring_id = recurringId,
                occurrence_date = occurrenceDateIso,
                created_by = createdBy,
                reviewed = if (reviewed) 1L else 0L,
            )
        }
    }
    
    fun observeAutoLinkReviewInbox(accountId: String?, limit: Long = 50L): Flow<List<AutoLinkReviewItem>> {
        return if (accountId == null) {
            db.lunchcashflowQueries.selectAutoUnreviewedLinksAllAccounts(limit)
                .asFlow()
                .mapToList(Dispatchers.Default)
                .map { rows ->
                    rows.map { r ->
                        AutoLinkReviewItem(
                            linkId = r.link_id,
                            transactionId = r.transaction_id,
                            transactionAccountId = r.txn_account_id,
                            transactionDateIso = r.txn_date,
                            transactionAmountCents = r.amount_cents,
                            transactionPayee = r.payee,
                            transactionNotes = r.notes,
                            transactionSource = r.source,
                            kind = RecurringLinkKind.valueOf(r.kind),
                            recurringId = r.recurring_id,
                            occurrenceDateIso = r.occurrence_date,
                            recurringName = r.recurring_name,
                            createdAtIso = r.created_at,
                        )
                    }
                }
        } else {
            db.lunchcashflowQueries.selectAutoUnreviewedLinksByAccount(accountId, limit)
                .asFlow()
                .mapToList(Dispatchers.Default)
                .map { rows ->
                    rows.map { r ->
                        AutoLinkReviewItem(
                            linkId = r.link_id,
                            transactionId = r.transaction_id,
                            transactionAccountId = r.txn_account_id,
                            transactionDateIso = r.txn_date,
                            transactionAmountCents = r.amount_cents,
                            transactionPayee = r.payee,
                            transactionNotes = r.notes,
                            transactionSource = r.source,
                            kind = RecurringLinkKind.valueOf(r.kind),
                            recurringId = r.recurring_id,
                            occurrenceDateIso = r.occurrence_date,
                            recurringName = r.recurring_name,
                            createdAtIso = r.created_at,
                        )
                    }
                }
        }
    }
    
    suspend fun autoLinkTransactionToSchedule(transactionId: String): Boolean {
        return withContext(Dispatchers.Default) {
            val already = db.lunchcashflowQueries.selectTransactionRecurringLinkByTransactionId(transactionId).executeAsOneOrNull()
            if (already != null) return@withContext false
    
            val txn = db.lunchcashflowQueries.selectTransactionById(transactionId).executeAsOneOrNull() ?: return@withContext false
            val txnDate = runCatching { LocalDate.parse(txn.date) }.getOrNull() ?: return@withContext false
            val amount = txn.amount_cents
            if (amount == 0L) return@withContext false
    
            val defaultWindowDays = 3
            val maxWindowDays = 7
            val start = txnDate.plus(-maxWindowDays, DateTimeUnit.DAY)
            val end = txnDate.plus(maxWindowDays, DateTimeUnit.DAY)
            val startIso = start.toString()
            val endIso = end.toString()
    
            fun sundayIndex(dow: DayOfWeek): Int = when (dow) {
                DayOfWeek.SUNDAY -> 0
                DayOfWeek.MONDAY -> 1
                DayOfWeek.TUESDAY -> 2
                DayOfWeek.WEDNESDAY -> 3
                DayOfWeek.THURSDAY -> 4
                DayOfWeek.FRIDAY -> 5
                DayOfWeek.SATURDAY -> 6
                else -> 0
            }
    
            fun isLeapYear(year: Int): Boolean {
                return (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
            }
    
            fun daysInMonth(year: Int, monthNumber: Int): Int {
                return when (monthNumber) {
                    1, 3, 5, 7, 8, 10, 12 -> 31
                    4, 6, 9, 11 -> 30
                    2 -> if (isLeapYear(year)) 29 else 28
                    else -> 30
                }
            }
    
            fun dueDateFor(dayOfMonth: Int, year: Int, monthNumber: Int): LocalDate {
                val lastDay = daysInMonth(year, monthNumber)
                val dom = dayOfMonth.coerceIn(1, lastDay)
                val month = kotlinx.datetime.Month.entries[monthNumber - 1]
                return LocalDate(year, month, dom)
            }
    
            fun occursOn(
                scheduleType: ScheduleType,
                scheduleStartDateIso: String?,
                dueDayOfWeek: Int?,
                dueDayOfMonth: Int,
                date: LocalDate,
            ): Boolean {
                return when (scheduleType) {
                    ScheduleType.MONTHLY -> {
                        val startAnchor = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                        val due = dueDateFor(dueDayOfMonth, date.year, date.monthNumber)
                        due == date && (startAnchor == null || date >= startAnchor)
                    }
    
                    ScheduleType.BIMONTHLY -> {
                        val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
                        if (date < base) return false
    
                        val baseIdx = base.year * 12 + (base.monthNumber - 1)
                        val curIdx = date.year * 12 + (date.monthNumber - 1)
                        val diffMonths = curIdx - baseIdx
                        if (diffMonths < 0 || diffMonths % 2 != 0) return false
    
                        dueDateFor(dueDayOfMonth, date.year, date.monthNumber) == date
                    }
    
                    ScheduleType.YEARLY -> {
                        val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
                        if (date < base) return false
                        if (date.monthNumber != base.monthNumber) return false
                        dueDateFor(dueDayOfMonth, date.year, base.monthNumber) == date
                    }
    
                    ScheduleType.WEEKLY -> {
                        val dow = dueDayOfWeek
                            ?: scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.dayOfWeek?.let(::sundayIndex)
                            ?: 0
                        val startAnchor = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                        sundayIndex(date.dayOfWeek) == dow && (startAnchor == null || date >= startAnchor)
                    }
    
                    ScheduleType.BIWEEKLY -> {
                        val base = scheduleStartDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
                        val dow = dueDayOfWeek ?: base.dayOfWeek.let(::sundayIndex)
                        if (date < base) return false
                        if (sundayIndex(date.dayOfWeek) != dow) return false
                        val diff = date.toEpochDays() - base.toEpochDays()
                        diff % 14 == 0
                    }
                }
            }
    
            fun normalize(s: String): String {
                return s.lowercase().map { ch -> if (ch.isLetterOrDigit()) ch else ' ' }.joinToString("")
                    .split(' ')
                    .filter { it.length >= 3 }
                    .joinToString(" ")
            }
    
            fun nameMatches(recurringName: String, payee: String?): Boolean {
                val p = payee?.trim().orEmpty()
                if (p.isBlank()) return false
                val a = normalize(recurringName)
                val b = normalize(p)
                if (a.isBlank() || b.isBlank()) return false
                return a.contains(b) || b.contains(a)
            }
    
            fun keywordsMatch(keywords: List<String>, payee: String?): Boolean {
                val p = normalize(payee?.trim().orEmpty())
                if (p.isBlank()) return false
                return keywords.any { kw ->
                    val n = normalize(kw)
                    n.isNotBlank() && p.contains(n)
                }
            }
    
            fun toleranceFor(expectedCents: Long, tolCents: Long, tolBps: Int): Long {
                val pct = (kotlin.math.abs(expectedCents) * tolBps.toLong()) / 10_000L
                return maxOf(tolCents.coerceAtLeast(0L), pct)
            }
    
            data class RuleConfig(
                val windowDays: Int,
                val tolCents: Long,
                val tolBps: Int,
                val keywords: List<String>,
                val enabled: Boolean,
            )
    
            fun ruleFor(kind: RecurringLinkKind, recurringId: String, fallbackName: String): RuleConfig {
                val r = db.lunchcashflowQueries.selectRecurringMatchRule(kind.name, recurringId).executeAsOneOrNull()
                if (r == null) {
                    return RuleConfig(
                        windowDays = defaultWindowDays,
                        tolCents = 0L,
                        tolBps = 0,
                        keywords = listOf(fallbackName),
                        enabled = true,
                    )
                }
    
                return RuleConfig(
                    windowDays = r.window_days.toInt().coerceIn(0, maxWindowDays),
                    tolCents = r.amount_tolerance_cents,
                    tolBps = r.amount_tolerance_bps.toInt(),
                    keywords = r.keywords_csv?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty().ifEmpty { listOf(fallbackName) },
                    enabled = r.enabled != 0L,
                )
            }
    
            // Build list of candidate dates in window
            val candidateDates = buildList<LocalDate> {
                var d = start
                while (d <= end) {
                    add(d)
                    d = d.plus(1, DateTimeUnit.DAY)
                    if (size > (maxWindowDays * 2 + 3)) break
                }
            }
    
            val payee = txn.payee
            val absAmount = kotlin.math.abs(amount)
    
            if (amount < 0L) {
                // Try match bills (outflows)
                val bills = db.lunchcashflowQueries.selectBillsByAccount(txn.account_id).executeAsList().map { r ->
                    Bill(
                        id = r.id,
                        accountId = r.account_id,
                        name = r.name,
                        amountType = AmountType.valueOf(r.amount_type),
                        defaultAmountCents = r.default_amount_cents,
                        scheduleType = ScheduleType.valueOf(r.schedule_type),
                        scheduleStartDateIso = r.schedule_start_date,
                        dueDayOfWeek = r.due_day_of_week?.toInt(),
                        dueDayOfMonth = r.due_day_of_month.toInt(),
                        active = r.active != 0L,
                    )
                }.filter { it.active }
    
                val overrides = db.lunchcashflowQueries.selectBillOverridesInRange(startIso, endIso).executeAsList()
                    .associate { (it.bill_id to it.date) to it.amount_cents }
    
                data class BillCandidate(val bill: Bill, val occDate: LocalDate, val score: Int)
    
                var best: BillCandidate? = null
                for (b in bills) {
                    val rule = ruleFor(RecurringLinkKind.BILL, b.id, b.name)
                    if (!rule.enabled) continue
    
                    for (d in candidateDates) {
                        val dayDiff = kotlin.math.abs(d.toEpochDays() - txnDate.toEpochDays())
                        if (dayDiff > rule.windowDays) continue
                        if (!occursOn(b.scheduleType, b.scheduleStartDateIso, b.dueDayOfWeek, b.dueDayOfMonth, d)) continue
    
                        val key = b.id to d.toString()
                        val expected = overrides[key] ?: b.defaultAmountCents
                        val tol = toleranceFor(expected, rule.tolCents, rule.tolBps)
                        val diff = kotlin.math.abs(kotlin.math.abs(expected) - absAmount)
    
                        val exactOverrideMatch = overrides[key]?.let { kotlin.math.abs(it) == absAmount } ?: false
    
                        val amountScore = when {
                            diff == 0L -> 4
                            diff <= tol -> 2
                            else -> 0
                        }
    
                        val amountOk = when (b.amountType) {
                            AmountType.FIXED -> amountScore > 0
                            AmountType.VARIABLE -> exactOverrideMatch || amountScore > 0
                        }
                        if (!amountOk) continue
    
                        val dayScore = when (dayDiff) {
                            0 -> 3
                            1 -> 2
                            2, 3 -> 1
                            else -> 0
                        }
    
                        val payeeScore = when {
                            keywordsMatch(rule.keywords, payee) -> 5
                            nameMatches(b.name, payee) -> 3
                            else -> 0
                        }
    
                        // For VARIABLE without an override, require some payee signal to reduce false positives.
                        if (b.amountType == AmountType.VARIABLE && !exactOverrideMatch && payeeScore == 0) continue
    
                        val score = dayScore + payeeScore + amountScore
    
                        if (best == null || score > best.score) best = BillCandidate(b, d, score)
                    }
                }
    
                val chosen = best
                if (chosen != null && chosen.score >= 6) {
                    db.lunchcashflowQueries.insertTransactionRecurringLinkWithMeta(
                        id = Ids.newId("trl"),
                        transaction_id = transactionId,
                        kind = RecurringLinkKind.BILL.name,
                        recurring_id = chosen.bill.id,
                        occurrence_date = chosen.occDate.toString(),
                        created_by = "AUTO",
                        reviewed = 0L,
                    )
                    return@withContext true
                }
            } else {
                // Try match income (inflows)
                val income = db.lunchcashflowQueries.selectIncomeByAccount(txn.account_id).executeAsList().map { r ->
                    IncomeEvent(
                        id = r.id,
                        accountId = r.account_id,
                        name = r.name,
                        amountType = AmountType.valueOf(r.amount_type),
                        defaultAmountCents = r.default_amount_cents,
                        scheduleType = ScheduleType.valueOf(r.schedule_type),
                        scheduleStartDateIso = r.schedule_start_date,
                        dueDayOfWeek = r.due_day_of_week?.toInt(),
                        dueDayOfMonth = r.due_day_of_month.toInt(),
                        active = r.active != 0L,
                    )
                }.filter { it.active }
    
                val overrides = db.lunchcashflowQueries.selectIncomeOverridesInRange(startIso, endIso).executeAsList()
                    .associate { (it.income_id to it.date) to it.amount_cents }
    
                data class IncomeCandidate(val inc: IncomeEvent, val occDate: LocalDate, val score: Int)
                var best: IncomeCandidate? = null
                for (inc in income) {
                    val rule = ruleFor(RecurringLinkKind.INCOME, inc.id, inc.name)
                    if (!rule.enabled) continue
    
                    for (d in candidateDates) {
                        val dayDiff = kotlin.math.abs(d.toEpochDays() - txnDate.toEpochDays())
                        if (dayDiff > rule.windowDays) continue
                        if (!occursOn(inc.scheduleType, inc.scheduleStartDateIso, inc.dueDayOfWeek, inc.dueDayOfMonth, d)) continue
    
                        val key = inc.id to d.toString()
                        val expected = overrides[key] ?: inc.defaultAmountCents
                        val tol = toleranceFor(expected, rule.tolCents, rule.tolBps)
                        val diff = kotlin.math.abs(kotlin.math.abs(expected) - absAmount)
    
                        val exactOverrideMatch = overrides[key]?.let { kotlin.math.abs(it) == absAmount } ?: false
    
                        val amountScore = when {
                            diff == 0L -> 4
                            diff <= tol -> 2
                            else -> 0
                        }
    
                        val amountOk = when (inc.amountType) {
                            AmountType.FIXED -> amountScore > 0
                            AmountType.VARIABLE -> exactOverrideMatch || amountScore > 0
                        }
                        if (!amountOk) continue
    
                        val dayScore = when (dayDiff) {
                            0 -> 3
                            1 -> 2
                            2, 3 -> 1
                            else -> 0
                        }
    
                        val payeeScore = when {
                            keywordsMatch(rule.keywords, payee) -> 5
                            nameMatches(inc.name, payee) -> 3
                            else -> 0
                        }
    
                        if (inc.amountType == AmountType.VARIABLE && !exactOverrideMatch && payeeScore == 0) continue
    
                        val score = dayScore + payeeScore + amountScore
    
                        if (best == null || score > best.score) best = IncomeCandidate(inc, d, score)
                    }
                }
    
                val chosen = best
                if (chosen != null && chosen.score >= 6) {
                    db.lunchcashflowQueries.insertTransactionRecurringLinkWithMeta(
                        id = Ids.newId("trl"),
                        transaction_id = transactionId,
                        kind = RecurringLinkKind.INCOME.name,
                        recurring_id = chosen.inc.id,
                        occurrence_date = chosen.occDate.toString(),
                        created_by = "AUTO",
                        reviewed = 0L,
                    )
                    return@withContext true
                }
            }
    
            false
        }
    }
    
    // endregion

}
