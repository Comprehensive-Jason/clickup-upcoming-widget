package net.jwowk.clickupwidget.data.model

import kotlinx.serialization.Serializable

/** What the widget body shows. Mirrors the iCUE states. */
@Serializable
enum class LoadState {
  /** Nothing fetched yet. */
  LOADING,
  /** No API token (and not in demo mode). */
  SETUP,
  /** Fetch failed and there is no cached data to fall back to. */
  ERROR,
  /** [WidgetSnapshot.tasks] is valid (possibly stale, see [WidgetSnapshot.offline]). */
  READY,
}

/**
 * Last fetched data for one widget. Written ONLY by the refresh path (RefreshWorker and the
 * complete worker's optimistic removal); read by the widget UI. Stored as JSON in the widget's
 * Glance preferences state under [WidgetStateKeys.SNAPSHOT].
 */
@Serializable
data class WidgetSnapshot(
  val loadState: LoadState = LoadState.LOADING,
  val tasks: List<TaskItem> = emptyList(),
  /** List-mode status order for the chips; empty in My Tasks mode. */
  val listStatuses: List<TaskStatus> = emptyList(),
  val workspaceName: String = "",
  val fetchedAtMs: Long = 0,
  /** True when the last refresh failed but cached [tasks] are still shown ("• offline"). */
  val offline: Boolean = false,
  /** The same, for a failure that isn't the connection ("ClickUp error (HTTP 500)"). */
  val problem: String? = null,
  /** With [LoadState.ERROR]: ClickUp rejected the token (401); tapping the widget opens the app to fix it. */
  val authError: Boolean = false,
  /** Human-readable error for the ERROR state, e.g. "Invalid API token — check settings". */
  val errorMessage: String? = null,
)

/**
 * Interactive, per-widget UI state (filter chips, filter bar, pending quick-completes, toast).
 * Written by widget action callbacks; stored as JSON under [WidgetStateKeys.UI].
 */
@Serializable
data class WidgetUiState(
  val filterBarOpen: Boolean = false,
  /** Selected status names. null = not yet resolved from WidgetConfig.statusDefault. */
  val selectedStatuses: Set<String>? = null,
  /** Selected Priority.key values. null = not yet seeded from WidgetConfig.priorityDefault. */
  val selectedPriorities: Set<String>? = null,
  /** Task ids tapped "complete" whose commit is still pending (Undo available). */
  val pendingCompletions: Set<String> = emptySet(),
  /** Transient message (e.g. "Could not complete task — try again"); hidden after [toastUntilMs]. */
  val toast: String? = null,
  val toastUntilMs: Long = 0,
  /**
   * When the manual refresh in flight started (0 = none). A time rather than a flag: a worker the system kills
   * never clears it, so it has to expire by itself or the Refresh button would stay dead (0.7.0 bug).
   */
  val refreshStartedMs: Long = 0,
) {
  /** A manual refresh started less than [REFRESH_TIMEOUT_MS] ago (header shows "Refreshing…", taps are ignored). */
  fun isRefreshing(nowMs: Long): Boolean = refreshStartedMs > 0 && nowMs - refreshStartedMs < REFRESH_TIMEOUT_MS

  /** Without a toast or refresh whose time is up. */
  fun withoutExpired(nowMs: Long): WidgetUiState {
    val toastOver = toast != null && toastUntilMs <= nowMs
    return copy(
      toast = if (toastOver) null else toast,
      toastUntilMs = if (toastOver) 0 else toastUntilMs,
      refreshStartedMs = if (isRefreshing(nowMs)) refreshStartedMs else 0,
    )
  }

  companion object {
    /** Longer than any real fetch (30 s call timeout, a page or two); after this a refresh counts as abandoned. */
    const val REFRESH_TIMEOUT_MS = 90_000L
  }
}

/** Keys inside each widget's Glance `Preferences` state. */
object WidgetStateKeys {
  /** String: JSON of [WidgetSnapshot]. */
  const val SNAPSHOT = "snapshot"
  /** String: JSON of [WidgetUiState]. */
  const val UI = "ui"
}
