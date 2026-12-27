package net.jwowk.clickupwidget.data.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import net.jwowk.clickupwidget.data.TaskLogic
import net.jwowk.clickupwidget.data.model.AccountInfo
import net.jwowk.clickupwidget.data.model.ClickUpApiException
import net.jwowk.clickupwidget.data.model.ListRef
import net.jwowk.clickupwidget.data.model.NewTask
import net.jwowk.clickupwidget.data.model.NoTokenException
import net.jwowk.clickupwidget.data.model.Priority
import net.jwowk.clickupwidget.data.model.TaskDetail
import net.jwowk.clickupwidget.data.model.TaskField
import net.jwowk.clickupwidget.data.model.TaskFetch
import net.jwowk.clickupwidget.data.model.TaskItem
import net.jwowk.clickupwidget.data.model.TaskStatus
import net.jwowk.clickupwidget.data.model.WidgetConfig
import net.jwowk.clickupwidget.data.model.Workspace
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * ClickUp API v2 client. Android-free so it can be unit-tested against MockWebServer.
 * Every call runs on Dispatchers.IO. Only the first page of any task list is read (iCUE parity).
 *
 * In-memory caches (account identity, list statuses and colors) are dropped whenever [tokenProvider]
 * returns a different token than on the previous call.
 */
class ClickUpApi(
  private val baseUrl: String,
  private val tokenProvider: () -> String?,
  private val client: OkHttpClient,
  private val clock: () -> Long = System::currentTimeMillis,
) {
  private class Identity(val userId: Long, val username: String, val email: String, val teams: List<Workspace>)

  private class CachedList(val statuses: List<TaskStatus>, val colorHex: String?, val loadedAt: Long)

  private val listCache = ConcurrentHashMap<String, CachedList>()
  @Volatile private var identity: Identity? = null
  @Volatile private var cachedFor: String? = null

  /** Verifies [token] (not the stored one) via /user + /team. Nothing is cached. */
  suspend fun verifyToken(token: String): AccountInfo {
    val id = loadIdentity(token)
    return AccountInfo(id.userId, id.username, id.email, id.teams)
  }

  suspend fun workspaces(): List<Workspace> = identity().teams

  /** All lists in [workspaceId]; [ListRef.path] is "Space / Folder" or "Space". */
  suspend fun lists(workspaceId: String): List<ListRef> {
    val spaces = getJson(path("team", workspaceId, "space") { addQueryParameter("archived", "false") })
      .array("spaces").mapNotNull { s ->
        val o = s.asObject() ?: return@mapNotNull null
        o.str("id")?.let { it to o.str("name").orEmpty() }
      }
    return coroutineScope {
      spaces.map { (spaceId, spaceName) ->
        async {
          val folders = getJson(path("space", spaceId, "folder") { addQueryParameter("archived", "false") })
          val loose = getJson(path("space", spaceId, "list") { addQueryParameter("archived", "false") })
          buildList {
            folders.array("folders").forEach { f ->
              val folder = f.asObject() ?: return@forEach
              val folderName = folder.str("name").orEmpty()
              folder.array("lists").forEach { l -> listRef(l, "$spaceName / $folderName")?.let(::add) }
            }
            loose.array("lists").forEach { l -> listRef(l, spaceName)?.let(::add) }
          }
        }
      }.awaitAll().flatten()
    }
  }

  /**
   * Open tasks per [config] (list mode or My Tasks mode); unfiltered and unsorted. ClickUp also answers 401
   * ("Team not authorized") for a list/workspace the token can't see, so a 401 here is re-checked against
   * /user: still 401 → bad token; otherwise → [ClickUpApiException] 403 (no access to that list/workspace).
   */
  suspend fun fetchTasks(config: WidgetConfig): TaskFetch = try {
    fetchTasksUnchecked(config)
  } catch (e: ClickUpApiException) {
    if (e.code != 401) throw e
    val token = checkToken()
    val tokenStillValid = try {
      getJson(path("user"), token)
      true
    } catch (check: ClickUpApiException) {
      if (check.code == 401) false else throw e
    }
    if (tokenStillValid) throw ClickUpApiException(403, "No access to this list or workspace") else throw e
  }

  private suspend fun fetchTasksUnchecked(config: WidgetConfig): TaskFetch {
    if (config.isListMode) {
      val tasks = allPages { page ->
        path("list", config.listId, "task") {
          addQueryParameter("include_closed", "false")
          addQueryParameter("subtasks", "true")
          addQueryParameter("page", page.toString())
        }
      }
      val statuses = bestEffort { listStatuses(config.listId) }.orEmpty()
      val teams = bestEffort { identity().teams }.orEmpty()
      return TaskFetch(
        tasks, workspaceName(teams, config.workspaceId).orEmpty(), statuses, config.workspaceId ?: teams.firstOrNull()?.id,
      )
    }
    val id = identity()
    val workspaceId = config.workspaceId ?: id.teams.firstOrNull()?.id ?: throw IllegalStateException("No workspace")
    val tasks = allPages { page ->
      path("team", workspaceId, "task") {
        addEncodedQueryParameter("assignees[]", id.userId.toString())
        addQueryParameter("include_closed", "false")
        addQueryParameter("subtasks", "true")
        addQueryParameter("order_by", "due_date")
        addQueryParameter("page", page.toString())
      }
    }
    return TaskFetch(tasks, workspaceName(id.teams, workspaceId).orEmpty(), emptyList(), workspaceId)
  }

  /**
   * Every page of a paged task listing (ClickUp returns up to 100 per page and `last_page`). The iCUE widget
   * read page 0 only, which silently dropped tasks for anyone with 100+ open tasks. Capped at [maxPages];
   * past that, the rest are dropped, or with [orFail] it throws.
   */
  private suspend fun allPages(maxPages: Int = MAX_PAGES, orFail: Boolean = false, url: (page: Int) -> HttpUrl): List<TaskItem> {
    val tasks = mutableListOf<TaskItem>()
    for (page in 0 until maxPages) {
      val body = getJson(url(page))
      val batch = body.array("tasks")
      batch.mapNotNullTo(tasks) { shapeTask(it) }
      val lastPage = body.asObject()?.get("last_page").asString()?.toBooleanStrictOrNull()
      if (lastPage == true || batch.size < PAGE_SIZE) break
      if (orFail && page == maxPages - 1) throw IOException("More than $maxPages pages")
    }
    return tasks.distinctBy { it.id }
  }

  /** Statuses of a list in configured order; cached per list id for [LIST_TTL_MS]. */
  suspend fun listStatuses(listId: String): List<TaskStatus> = list(listId).statuses

  /**
   * [fetch]'s tasks with what ClickUp doesn't send along with them: their lists' colors and their subtask counts.
   * Both are extras, so whatever fails or is slow keeps the value it has in [fetch].
   */
  suspend fun withExtras(fetch: TaskFetch): List<TaskItem> {
    val tasks = fetch.tasks
    val listIds = tasks.mapNotNull { it.listId }.distinct().take(MAX_LISTS)
    return withContext(Dispatchers.IO) {
      val colors = listIds.map { id ->
        async { id to (withTimeoutOrNull(LIST_TIMEOUT_MS) { bestEffort { list(id, COLOR_TTL_MS) } } ?: listCache[id]) }
      }
      val children = withTimeoutOrNull(SUBTASKS_TIMEOUT_MS) { bestEffort { subtasks(fetch.workspaceId, listIds) } }
      val listOf = colors.awaitAll().toMap()
      tasks.map { task ->
        val list = listOf[task.listId]
        val colored = if (list == null) task else task.copy(listColorHex = list.colorHex)
        if (children == null) return@map colored
        val subs = children[task.id].orEmpty()
        colored.copy(subtaskCount = subs.size, subtasksDone = subs.count { it.isDone })
      }
    }
  }

  /**
   * Every subtask in [listIds], by parent id. Needs its own query because the widget's tasks leave out subtasks that
   * are closed or someone else's. All or nothing: part of the lists would give wrong counts.
   */
  private suspend fun subtasks(workspaceId: String?, listIds: List<String>): Map<String, List<TaskItem>> {
    if (workspaceId == null || listIds.isEmpty()) return emptyMap()
    return allPages(MAX_SUBTASK_PAGES, orFail = true) { page ->
      path("team", workspaceId, "task") {
        listIds.forEach { addQueryParameter("list_ids[]", it) }
        addQueryParameter("include_closed", "true")
        addQueryParameter("subtasks", "true")
        addQueryParameter("page", page.toString())
      }
    }.filter { it.parentId != null }.groupBy { it.parentId!! }
  }

  private suspend fun list(listId: String, maxAgeMs: Long = LIST_TTL_MS): CachedList {
    checkToken()
    listCache[listId]?.let { if (clock() - it.loadedAt < maxAgeMs) return it }
    val body = getJson(path("list", listId))
    val statuses = body
      .array("statuses").mapNotNull { s ->
        val o = s.asObject() ?: return@mapNotNull null
        val name = o.str("status") ?: return@mapNotNull null
        TaskStatus(
          name = name,
          colorHex = o.str("color") ?: "#888888",
          type = o.str("type").orEmpty(),
          orderIndex = o.long("orderindex")?.toInt() ?: 0,
        )
      }
      .sortedBy { it.orderIndex }
    return CachedList(statuses, listColor(body), clock()).also { listCache[listId] = it }
  }

  /**
   * Description + direct subtasks. Primary endpoint first; if it yields no subtasks, the team-level
   * `parent` query. Throws only when the primary failed AND the fallback also failed.
   */
  suspend fun taskDetail(task: TaskItem): TaskDetail {
    var description = ""
    var fresh: TaskItem? = null
    var fields: List<TaskField> = emptyList()
    var subs: List<TaskItem> = emptyList()
    var primaryError: Exception? = null
    try {
      val full = getJson(path("task", task.id) { addQueryParameter("include_subtasks", "true") })
      val obj = full.asObject()
      if (obj != null) {
        description = (obj.str("text_content")?.takeIf { it.isNotBlank() } ?: obj.str("description").orEmpty())
          .trim().take(MAX_DESCRIPTION)
        fresh = shapeTask(obj, task)
        fields = taskFields(obj)
        subs = full.array("subtasks").mapNotNull { shapeTask(it, task) }
          .filter { it.parentId == null || it.parentId == task.id }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      primaryError = e
    }
    if (subs.isEmpty()) {
      try {
        subs = fetchSubtasksViaParent(task)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (primaryError != null) throw primaryError
      }
    }
    return TaskDetail(fresh ?: task, description, subs, fields)
  }

  /** Moves the task to its list's closed status. */
  suspend fun completeTask(taskId: String, listId: String) {
    val closed = TaskLogic.findClosedStatus(listStatuses(listId))
      ?: throw IllegalStateException("No closed status on list")
    setStatus(taskId, closed.name, listId)
  }

  /** On [ClickUpApiException] the cached statuses ([listId]'s, or all if unknown) are dropped, so a renamed status recovers. */
  suspend fun setStatus(taskId: String, status: String, listId: String? = null) {
    val token = checkToken()
    val body = buildJsonObject { put("status", status) }.toString().toRequestBody(JSON_MEDIA)
    try {
      execute(authed(path("task", taskId), token).put(body).build()) { }
    } catch (e: ClickUpApiException) {
      if (listId != null) listCache.remove(listId) else listCache.clear()
      throw e
    }
  }

  /** PUT /task/{id} {"priority": 1..4}, or {"priority": null} to clear it ([Priority.NONE]). */
  suspend fun setPriority(taskId: String, priority: Priority) {
    val token = checkToken()
    val body = buildJsonObject {
      put("priority", priority.apiValue?.let { JsonPrimitive(it) } ?: JsonNull)
    }.toString().toRequestBody(JSON_MEDIA)
    execute(authed(path("task", taskId), token).put(body).build()) { }
  }

  /**
   * POST /list/{listId}/task; returns the created task as shaped by the response (nothing inherited).
   * A blank name throws [IllegalArgumentException] before any request. `assignToMe` assigns the token's user.
   */
  suspend fun createTask(task: NewTask): TaskItem {
    val name = task.name.trim()
    require(name.isNotEmpty()) { "Task name must not be blank" }
    val token = checkToken()
    val me = if (task.assignToMe) identity().userId.takeIf { it > 0 } else null
    val body = buildJsonObject {
      put("name", name)
      if (task.description.isNotBlank()) put("description", task.description)
      task.status?.takeIf { it.isNotBlank() }?.let { put("status", it) }
      task.priority.apiValue?.let { put("priority", it) }
      task.dueMs?.let {
        put("due_date", it)
        put("due_date_time", false)
      }
      if (me != null) put("assignees", JsonArray(listOf(JsonPrimitive(me))))
    }.toString().toRequestBody(JSON_MEDIA)
    val created = execute(authed(path("list", task.listId, "task"), token).post(body).build()) { JSON.parseToJsonElement(it) }
    val shaped = shapeTask(created) ?: throw IOException("Unexpected response creating task")
    return shaped.copy(listColorHex = listCache[task.listId]?.colorHex)
  }

  private suspend fun fetchSubtasksViaParent(parent: TaskItem): List<TaskItem> {
    val teamId = parent.teamId ?: identity().teams.firstOrNull()?.id ?: return emptyList()
    return getJson(path("team", teamId, "task") {
      addQueryParameter("parent", parent.id)
      addQueryParameter("subtasks", "true")
      addQueryParameter("include_closed", "true")
    }).array("tasks").mapNotNull { shapeTask(it, parent) }.filter { it.parentId == parent.id }
  }

  // ---- identity / token ----

  /** The stored token; drops the caches if it changed since the last call. */
  private fun checkToken(): String {
    val token = tokenProvider()?.takeIf { it.isNotBlank() } ?: throw NoTokenException()
    if (token != cachedFor) {
      synchronized(this) {
        if (token != cachedFor) {
          listCache.clear()
          identity = null
          cachedFor = token
        }
      }
    }
    return token
  }

  private suspend fun identity(): Identity {
    val token = checkToken()
    identity?.let { return it }
    val loaded = loadIdentity(token)
    // Keep it only if the stored token did not change while loading.
    if (token == cachedFor && loaded.userId > 0) identity = loaded
    return loaded
  }

  private suspend fun loadIdentity(token: String): Identity {
    val user = getJson(path("user"), token).asObject()?.get("user").asObject()
    val teams = getJson(path("team"), token).array("teams").mapNotNull { t ->
      val o = t.asObject() ?: return@mapNotNull null
      o.str("id")?.let { Workspace(it, o.str("name").orEmpty()) }
    }
    return Identity(
      userId = user?.long("id") ?: 0L,
      username = user?.str("username").orEmpty(),
      email = user?.str("email").orEmpty(),
      teams = teams,
    )
  }

  private fun workspaceName(teams: List<Workspace>, workspaceId: String?): String? =
    (if (workspaceId == null) teams.firstOrNull() else teams.firstOrNull { it.id == workspaceId })?.name

  private inline fun <T> bestEffort(block: () -> T): T? = try {
    block()
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    null
  }

  // ---- HTTP ----

  private fun path(vararg segments: String, query: HttpUrl.Builder.() -> Unit = {}): HttpUrl =
    baseUrl.toHttpUrl().newBuilder().apply { segments.forEach { addPathSegment(it) } }.apply(query).build()

  private fun authed(url: HttpUrl, token: String): Request.Builder =
    Request.Builder().url(url).header("Authorization", token).header("Accept", "application/json")

  /** GET [url] with [token] (default: the stored token) and parse the body as JSON. */
  private suspend fun getJson(url: HttpUrl, token: String? = null): JsonElement {
    val t = token ?: checkToken()
    return execute(authed(url, t).get().build()) { body -> JSON.parseToJsonElement(body) }
  }

  /** Runs [request] asynchronously so coroutine cancellation (e.g. a replaced worker) cancels the HTTP call. */
  private suspend fun <T> execute(request: Request, parse: (String) -> T): T {
    val call = client.newCall(request)
    val response = suspendCancellableCoroutine { cont ->
      cont.invokeOnCancellation { call.cancel() }
      call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
        override fun onResponse(call: Call, response: Response) = cont.resume(response) { _, r, _ -> r.close() }
      })
    }
    try {
      return withContext(Dispatchers.IO) {
        if (response.code == 401) throw ClickUpApiException(401, "Invalid API token")
        if (!response.isSuccessful) throw ClickUpApiException(response.code)
        parse(response.body?.string().orEmpty())
      }
    } finally {
      response.close()
    }
  }

  private fun listRef(e: JsonElement, path: String): ListRef? {
    val o = e.asObject() ?: return null
    val id = o.str("id") ?: return null
    return ListRef(id, o.str("name").orEmpty(), path)
  }

  companion object {
    private const val MAX_DESCRIPTION = 4000
    private const val PAGE_SIZE = 100
    private const val MAX_SNIPPET = 200
    private val WHITESPACE = Regex("\\s+")
    /** "Claude: created 2026-11-29." and the like, which would otherwise be all the widget shows. */
    private val AI_STAMP = Regex("^Claude: \\w+ \\d{4}-\\d{2}-\\d{2}[^.]*\\.\\s*")
    private const val MAX_PAGES = 10
    /** The subtask query returns every task in the lists, finished ones too, so it needs more room. */
    private const val MAX_SUBTASK_PAGES = 30
    private const val LIST_TTL_MS = 10 * 60 * 1000L
    /** Longer than a refresh period: colors rarely change, and each list costs a request. */
    private const val COLOR_TTL_MS = 60 * 60 * 1000L
    private const val LIST_TIMEOUT_MS = 8_000L
    private const val SUBTASKS_TIMEOUT_MS = 45_000L
    /** Keeps one widget's refresh under ClickUp's 100 requests a minute. */
    private const val MAX_LISTS = 30
    /** How ClickUp writes "no color" on a list. */
    private val NO_COLOR = setOf("", "#fff", "#ffffff", "none")
    private const val UNTITLED = "(untitled)"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val JSON = Json { ignoreUnknownKeys = true; isLenient = true }

    /** One line, so the widget caches little per task and never shows a blank first line. */
    private fun snippet(text: String?): String = 
      text.orEmpty().replace(WHITESPACE, " ").trim().replace(AI_STAMP, "").take(MAX_SNIPPET)

    /** A list's color: ClickUp keeps it in the list's "status" object. */
    private fun listColor(list: JsonElement): String? =
      list.asObject()?.get("status").asObject()?.str("color")?.takeIf { it.trim().lowercase() !in NO_COLOR }

    /**
     * ClickUp task JSON → [TaskItem], leniently. Subtasks carry `list: null`; when [inherit] is given,
     * its listId/listName/teamId fill the gap. Returns null for objects without an id.
     */
    internal fun shapeTask(e: JsonElement, inherit: TaskItem? = null): TaskItem? {
      val o = e.asObject() ?: return null
      val id = o.str("id") ?: return null
      val list = o["list"].asObject()
      val status = o["status"].asObject()
      val priority = o["priority"].asObject()
      val tags = o.array("tags")
      val requester = requesterField(o)
      return TaskItem(
        id = id,
        name = o.str("name")?.takeIf { it.isNotBlank() } ?: UNTITLED,
        listId = list?.str("id") ?: inherit?.listId,
        listName = list?.str("name") ?: inherit?.listName.orEmpty(),
        listColorHex = inherit?.listColorHex,
        dueMs = o.long("due_date")?.takeIf { it > 0 },
        priority = Priority.fromKey(priority?.str("priority")),
        status = status?.str("status").orEmpty(),
        statusColorHex = status?.str("color")?.takeIf { it.isNotBlank() } ?: "#888888",
        statusType = status?.str("type").orEmpty(),
        tags = tags.mapNotNull { it.asObject()?.str("name") },
        tagColors = tags.mapNotNull { t ->
          val tag = t.asObject() ?: return@mapNotNull null
          val name = tag.str("name") ?: return@mapNotNull null
          tag.str("tag_bg")?.takeIf { it.isNotBlank() }?.let { name to it }
        }.toMap(),
        requester = requester?.first?.trim()?.takeIf { it.isNotEmpty() },
        url = o.str("url"),
        parentId = o.str("parent"),
        estimateMs = o.long("time_estimate")?.takeIf { it > 0 },
        snippet = snippet(o.str("text_content") ?: o.str("description")),
        teamId = o.str("team_id") ?: inherit?.teamId,
      )
    }
  }
}
