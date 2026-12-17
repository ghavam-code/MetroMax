package ir.metromax.ui.online

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metromax.R
import ir.metromax.online.AdminCredentials
import ir.metromax.online.AdminOnlineClient
import ir.metromax.online.OnlineCell
import ir.metromax.online.OnlineCellLabels
import ir.metromax.online.OnlineColumn
import ir.metromax.online.OnlineDataProtocol
import ir.metromax.online.OnlineResult
import ir.metromax.online.OnlineTable
import ir.metromax.online.RideInReview
import ir.metromax.ui.MetroViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Keeps table and row navigation in memory, without placing any authentication data in saved state. */
sealed interface OnlineDataState {
    data class SignedOut(val error: OnlineResult.Failure? = null) : OnlineDataState
    data class Tables(
        val list: List<OnlineTable> = emptyList(),
        val loading: Boolean = false,
        val error: OnlineResult.Failure? = null,
        /** Odd rides waiting for the administrator's decision (loaded with the tables). */
        val review: List<RideInReview> = emptyList(),
    ) : OnlineDataState

    /** Keeps base metadata and view metadata separate so upload previews never hide the original schema. */
    data class Rows(
        val table: OnlineTable,
        val page: Long,
        val total: Long,
        val rows: List<Map<String, OnlineCell>> = emptyList(),
        val columns: List<OnlineColumn> = emptyList(),
        val gridColumns: List<OnlineColumn> = emptyList(),
        val loading: Boolean = false,
        val error: OnlineResult.Failure? = null,
    ) : OnlineDataState
}

/** Loads only on entry or explicit navigation/reload; lifecycle changes never start a polling timer. */
class OnlineDataViewModel(application: Application) : MetroViewModel(application) {
    private val client = AdminOnlineClient(
        OnlineCellLabels(
            application.getString(R.string.online_data_yes),
            application.getString(R.string.online_data_no),
            application.getString(R.string.online_data_null),
            application.getString(R.string.online_data_ellipsis),
        )
    )
    private val mutableState = MutableStateFlow<OnlineDataState>(OnlineDataState.SignedOut())
    val state = mutableState.asStateFlow()
    private val mutableLastRefresh = MutableStateFlow<Long?>(null)
    val lastRefresh = mutableLastRefresh.asStateFlow()
    private val mutableSigningIn = MutableStateFlow(false)
    val signingIn = mutableSigningIn.asStateFlow()
    private var cachedTables = OnlineDataState.Tables()
    private var cachedTablesRefresh: Long? = null
    private var authJob: Job? = null
    private var requestJob: Job? = null
    private var leftAtMillis: Long? = null

    /** Approves or rejects one waiting ride; it leaves the list once the server has taken the decision. */
    fun decideRide(ride: RideInReview, approve: Boolean) {
        viewModelScope.launch {
            val result = client.decideRide(ride.rideId, approve)
            val current = mutableState.value as? OnlineDataState.Tables ?: return@launch
            mutableState.value = when (result) {
                is OnlineResult.Success -> current.copy(review = current.review - ride)
                    .also { cachedTables = it }

                is OnlineResult.Failure -> current.copy(error = result)
            }
        }
    }

    /** Uses only this admin build's account; the protected overview must verify membership before showing tables. */
    fun signIn(email: String, password: String) {
        if (mutableSigningIn.value || !AdminCredentials.areConfigured(email, password)) return
        mutableSigningIn.value = true
        mutableState.value = OnlineDataState.SignedOut()
        authJob = viewModelScope.launch {
            try {
                when (val result = client.signIn(email.trim(), password)) {
                    is OnlineResult.Failure -> mutableState.value =
                        OnlineDataState.SignedOut(result)

                    is OnlineResult.Success -> {
                        when (val overview = client.overview()) {
                            is OnlineResult.Failure -> {
                                client.signOut()
                                mutableState.value = OnlineDataState.SignedOut(overview)
                            }

                            is OnlineResult.Success -> {
                                mutableLastRefresh.value = System.currentTimeMillis()
                                cachedTablesRefresh = mutableLastRefresh.value
                                navigate(OnlineDataState.Tables(overview.value))
                            }
                        }
                    }
                }
            } finally {
                mutableSigningIn.value = false
            }
        }
    }

    /** Cancels requests before forgetting a stale or rejected session and its previously displayed rows. */
    private fun clearSession() {
        authJob?.cancel()
        requestJob?.cancel()
        client.signOut()
        cachedTables = OnlineDataState.Tables()
        cachedTablesRefresh = null
        mutableLastRefresh.value = null
        mutableState.value = OnlineDataState.SignedOut()
    }

    /** Opens a server-supplied table at the first page, never a fabricated table name. */
    fun openTable(table: OnlineTable) {
        navigate(OnlineDataState.Rows(table, 0, table.rowCount))
        mutableLastRefresh.value = null
        reload()
    }

    /** Returns to the last loaded overview without silently reloading its counts. */
    fun tables() {
        navigate(cachedTables)
        mutableLastRefresh.value = cachedTablesRefresh
    }

    /** Loads a requested bounded page only after the owner uses a paging control. */
    fun page(page: Long) {
        val current = mutableState.value as? OnlineDataState.Rows ?: return
        if (current.table.sortColumns.isNullOrEmpty() || current.loading || page == current.page || page !in 0 until OnlineDataProtocol.pageCount(
                current.total
            )
        ) return
        navigate(current.copy(page = page, rows = emptyList(), error = null))
        mutableLastRefresh.value = null
        reload()
    }

    /** Checks session age only on return and cancels unfinished work when the screen leaves STARTED. */
    suspend fun runVisible() {
        if (OnlineDataProtocol.sessionIsStale(
                leftAtMillis,
                System.currentTimeMillis()
            )
        ) clearSession()
        leftAtMillis = null
        try {
            awaitCancellation()
        } finally {
            leftAtMillis = System.currentTimeMillis()
            authJob?.cancel()
            requestJob?.cancel()
            mutableSigningIn.value = false
            if (mutableState.value is OnlineDataState.SignedOut) client.signOut()
        }
    }

    /** Cancels the previous page immediately so its response cannot overwrite the new destination. */
    private fun navigate(target: OnlineDataState) {
        requestJob?.cancel()
        mutableState.value = target
        if (target is OnlineDataState.Tables) {
            cachedTables = target
        }
    }

    /** Starts exactly one user-requested load, preserving the current snapshot if it fails. */
    fun reload() {
        if (requestJob?.isActive == true) return
        requestJob = viewModelScope.launch { refresh() }
    }

    /** Publishes rows and schema together; cancellation restores a non-loading snapshot without replacing a new destination. */
    private suspend fun refresh() {
        val previous = mutableState.value
        val loading = when (previous) {
            is OnlineDataState.Tables -> previous.copy(loading = true, error = null)
            is OnlineDataState.Rows -> previous.copy(loading = true, error = null)
            is OnlineDataState.SignedOut -> return
        }
        try {
            mutableState.value = loading
            val result: OnlineResult<OnlineDataState> = when (val target = previous) {
                is OnlineDataState.Tables -> when (val response = client.overview()) {
                    is OnlineResult.Failure -> response
                    is OnlineResult.Success -> {
                        val review =
                            (client.ridesInReview() as? OnlineResult.Success)?.value.orEmpty()
                        OnlineResult.Success(
                            OnlineDataState.Tables(
                                response.value,
                                review = review
                            )
                        )
                    }
                }

                is OnlineDataState.Rows -> loadRows(target)
                is OnlineDataState.SignedOut -> return
            }
            currentCoroutineContext().ensureActive()
            when (result) {
                is OnlineResult.Failure -> {
                    if (client.session == null) {
                        clearSession()
                        mutableState.value = OnlineDataState.SignedOut(result)
                    } else {
                        mutableState.value = when (previous) {
                            is OnlineDataState.Tables -> previous.copy(
                                loading = false,
                                error = result
                            )

                            is OnlineDataState.Rows -> previous.copy(
                                loading = false,
                                error = result
                            )

                            is OnlineDataState.SignedOut -> OnlineDataState.SignedOut(result)
                        }
                    }
                }

                is OnlineResult.Success -> {
                    mutableState.value = result.value
                    mutableLastRefresh.value = System.currentTimeMillis()
                    if (result.value is OnlineDataState.Tables) {
                        cachedTables = result.value
                        cachedTablesRefresh = mutableLastRefresh.value
                    }
                }
            }
        } finally {
            if (mutableState.value == loading) {
                mutableState.value = when (previous) {
                    is OnlineDataState.Tables -> previous.copy(loading = false)
                    is OnlineDataState.Rows -> previous.copy(loading = false)
                    is OnlineDataState.SignedOut -> previous
                }
            }
        }
    }

    /** Includes the base upload schema and preview comments while the grid uses only the selected view's columns. */
    private suspend fun loadRows(target: OnlineDataState.Rows): OnlineResult<OnlineDataState.Rows> {
        val columns = when (val response = client.columns(target.table.name)) {
            is OnlineResult.Failure -> return response
            is OnlineResult.Success -> response.value
        }
        val relation = OnlineDataProtocol.rowsTable(target.table.name)
        val gridColumns = if (relation == target.table.name) columns else when (val response =
            client.columns(relation)) {
            is OnlineResult.Failure -> return response
            is OnlineResult.Success -> response.value
        }
        return when (val response = client.rows(
            target.table,
            target.page * OnlineDataProtocol.PAGE_SIZE,
            OnlineDataProtocol.PAGE_SIZE
        )) {
            is OnlineResult.Failure -> response
            is OnlineResult.Success -> OnlineResult.Success(
                target.copy(
                    total = response.value.total,
                    rows = response.value.rows,
                    columns = OnlineDataProtocol.displayColumns(columns, gridColumns),
                    gridColumns = gridColumns,
                    loading = false,
                    error = null,
                )
            )
        }
    }
}
