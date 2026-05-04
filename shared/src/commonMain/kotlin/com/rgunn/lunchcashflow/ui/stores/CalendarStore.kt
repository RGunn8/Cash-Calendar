package com.rgunn.lunchcashflow.ui.stores

import com.rgunn.lunchcashflow.data.LocalRepository
import com.rgunn.lunchcashflow.mvi.BaseStore
import com.rgunn.lunchcashflow.ui.screens.CalendarDataMode
import com.rgunn.lunchcashflow.ui.screens.CalendarView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private fun todayLocalDate(): LocalDate {
    return Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
}

class CalendarStore(
    private val repo: LocalRepository,
) : BaseStore<CalendarConfigState, CalendarIntent, CalendarEffect>(
    CalendarConfigState(anchorDate = todayLocalDate())
) {

    private val calendarSelectedAccountsKey = "calendar_selected_account_ids"
    private val calendarViewKey = "calendar_view"
    private val calendarHorizonDaysKey = "calendar_horizon_days" // legacy
    private val calendarModeKey = "calendar_mode" // forecast | actuals

    init {
        scope.launch {
            repo.observeSyncStateBoolean("onboarding_dismissed", default = false)
                .collectLatest { dismissed ->
                    reduce { it.copy(onboardingDismissed = dismissed) }
                }
        }
    }

    override suspend fun handleIntent(intent: CalendarIntent) {
        when (intent) {
            is CalendarIntent.SetIncludedAccountIds -> setIncludedAccounts(intent.ids)
            is CalendarIntent.SetSelectedAccountIds -> setSelectedAccounts(intent.ids)
            is CalendarIntent.SetView -> {
                reduce { it.copy(view = intent.view) }
                persistIfLoaded()
            }

            is CalendarIntent.SetDataMode -> {
                reduce { it.copy(dataMode = intent.mode) }
                persistIfLoaded()
            }

            CalendarIntent.Prev -> shiftAnchor(prev = true)
            CalendarIntent.Next -> shiftAnchor(prev = false)
            CalendarIntent.Today -> reduce { it.copy(anchorDate = todayLocalDate()) }
            is CalendarIntent.SetAnchorDate -> reduce { it.copy(anchorDate = intent.date) }

            CalendarIntent.DismissOnboarding -> repo.setSyncState("onboarding_dismissed", "true")
        }
    }

    private fun shiftAnchor(prev: Boolean) {
        val s = state.value
        val deltaMonths = if (prev) -1 else 1

        val nextAnchor = if (s.view == CalendarView.MONTH) {
            monthShiftStart(s.anchorDate, deltaMonths)
        } else {
            val step = (s.view.days ?: 14)
            val deltaDays = if (prev) -step else step
            LocalDate.fromEpochDays(s.anchorDate.toEpochDays() + deltaDays)
        }

        reduce { it.copy(anchorDate = nextAnchor) }
    }

    private fun monthShiftStart(date: LocalDate, deltaMonths: Int): LocalDate {
        val y0 = date.year
        val m0 = date.monthNumber
        val total = (y0 * 12 + (m0 - 1)) + deltaMonths
        val y = total / 12
        val m = (total % 12) + 1
        return LocalDate(y, kotlinx.datetime.Month(m), 1)
    }

    private suspend fun setIncludedAccounts(ids: Set<String>) {
        if (ids == state.value.includedAccountIds) return

        reduce { it.copy(includedAccountIds = ids) }

        if (!state.value.configLoaded && ids.isNotEmpty()) {
            loadPersistedConfig(ids)
            return
        }

        // Sanitize selection if accounts changed
        if (state.value.configLoaded) {
            val sanitized = state.value.selectedAccountIds.intersect(ids)
            val effective = if (sanitized.isEmpty() && ids.isNotEmpty()) ids else sanitized
            if (effective != state.value.selectedAccountIds) {
                reduce { it.copy(selectedAccountIds = effective) }
                persistIfLoaded()
            }
        } else {
            // Before config loads, default to all included.
            if (state.value.selectedAccountIds.isEmpty() && ids.isNotEmpty()) {
                reduce { it.copy(selectedAccountIds = ids) }
            }
        }
    }

    private suspend fun loadPersistedConfig(includedIds: Set<String>) {
        val savedAccountsCsv = repo.getSyncState(calendarSelectedAccountsKey)
        val savedIds = savedAccountsCsv
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            .orEmpty()

        val effectiveIds = savedIds.intersect(includedIds).ifEmpty { includedIds }

        val savedMode = repo.getSyncState(calendarModeKey)?.trim()?.lowercase()
        val dataMode = when (savedMode) {
            "actual", "actuals" -> CalendarDataMode.ACTUALS
            else -> CalendarDataMode.FORECAST
        }

        val savedView = repo.getSyncState(calendarViewKey)
        val view = when (savedView?.trim()?.lowercase()) {
            "month" -> CalendarView.MONTH
            "7" -> CalendarView.D7
            "14" -> CalendarView.D14
            "30" -> CalendarView.MONTH
            else -> {
                // Legacy migration: map horizon days to view.
                val savedHorizonDays = repo.getSyncState(calendarHorizonDaysKey)?.toIntOrNull()
                when (savedHorizonDays) {
                    7 -> CalendarView.D7
                    14 -> CalendarView.D14
                    30 -> CalendarView.MONTH
                    else -> CalendarView.MONTH
                }
            }
        }

        reduce {
            it.copy(
                selectedAccountIds = effectiveIds,
                view = view,
                dataMode = dataMode,
                configLoaded = true,
            )
        }

        // Persist view/mode if we loaded via legacy keys so future loads are consistent.
        persistIfLoaded()
    }

    private suspend fun setSelectedAccounts(ids: Set<String>) {
        val included = state.value.includedAccountIds
        val sanitized = ids.intersect(included)
        val effective = if (sanitized.isEmpty() && included.isNotEmpty()) included else sanitized

        if (effective == state.value.selectedAccountIds) return
        reduce { it.copy(selectedAccountIds = effective) }
        persistIfLoaded()
    }

    private suspend fun persistIfLoaded() {
        val s = state.value
        if (!s.configLoaded) return

        repo.setSyncState(calendarSelectedAccountsKey, s.selectedAccountIds.joinToString(","))
        repo.setSyncState(
            calendarViewKey,
            when (s.view) {
                CalendarView.MONTH -> "month"
                CalendarView.D7 -> "7"
                CalendarView.D14 -> "14"
            }
        )
        repo.setSyncState(
            calendarModeKey,
            when (s.dataMode) {
                CalendarDataMode.FORECAST -> "forecast"
                CalendarDataMode.ACTUALS -> "actuals"
            }
        )
    }
}

data class CalendarConfigState(
    val includedAccountIds: Set<String> = emptySet(),
    val selectedAccountIds: Set<String> = emptySet(),
    val view: CalendarView = CalendarView.MONTH,
    val dataMode: CalendarDataMode = CalendarDataMode.FORECAST,
    val configLoaded: Boolean = false,
    val onboardingDismissed: Boolean = false,
    val anchorDate: LocalDate,
)

sealed interface CalendarIntent {
    data class SetIncludedAccountIds(val ids: Set<String>) : CalendarIntent
    data class SetSelectedAccountIds(val ids: Set<String>) : CalendarIntent
    data class SetView(val view: CalendarView) : CalendarIntent
    data class SetDataMode(val mode: CalendarDataMode) : CalendarIntent
    data class SetAnchorDate(val date: LocalDate) : CalendarIntent

    data object Prev : CalendarIntent
    data object Next : CalendarIntent
    data object Today : CalendarIntent

    data object DismissOnboarding : CalendarIntent
}

sealed interface CalendarEffect
