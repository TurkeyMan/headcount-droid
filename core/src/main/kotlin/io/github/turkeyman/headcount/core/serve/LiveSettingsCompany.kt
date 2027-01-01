// The settings of the company as a whole and of the server it is on: the company itself, its projects, the accounts
// its agents run on, who may sign in and what they may open, and how the server was started.
package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.Row
import io.github.turkeyman.headcount.core.settings.RowAction
import io.github.turkeyman.headcount.core.settings.Section
import io.github.turkeyman.headcount.core.settings.SettingsPage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()
private fun JsonObject.flag(key: String): Boolean = text(key).let { it == "true" || it == "1" }
private fun JsonObject.has(key: String): Boolean = this[key].let { it != null && it !is JsonNull }
private fun JsonElement?.list(key: String): List<JsonObject> = ((this as? JsonArray) ?: (this as? JsonObject)?.get(key) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
private fun JsonObject.child(key: String): JsonObject? = this[key] as? JsonObject
private fun id(text: String): JsonPrimitive = text.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(text)

/** The short name a new thing is known by, made from what it is called. Throws with words for the person where nothing is left of it. */
internal fun shortName(text: String, what: String): String =
    text.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { throw IllegalArgumentException("Give it a $what with a letter or a digit in it.") }

private val SIGN_IN = mapOf("default" to "the sign-in of the computer", "config_dir" to "a profile folder", "api_key_env" to "a key in an environment variable")
private val HEALTH = listOf("green" to "On track", "amber" to "At risk", "red" to "In trouble")
private val STATUS = listOf("active" to "Active", "paused" to "Paused", "complete" to "Complete")

private fun fullest(account: JsonObject): String? =
    account.child("usage").list("windows").mapNotNull { it.text("used_pct").toDoubleOrNull() }.maxOrNull()?.let { "fullest limit ${it.roundToInt()}% used" }

private fun moment(text: String): java.time.Instant? = try { java.time.OffsetDateTime.parse(text).toInstant() } catch (_: Exception) { null }

/**
 * A check of an account's limits that failed after one that succeeded leaves the figures as they were: the failure, as
 * the server kept it within the reading or on the account, or null. One from before the figures is not told.
 */
internal fun failedSince(account: JsonObject?): JsonObject? {
    val usage = account?.child("usage")?.takeIf { (it["ok"] as? JsonPrimitive)?.let { ok -> !ok.isString && ok.content == "true" } == true } ?: return null
    val failed = (usage.child("failed_probe") ?: account?.child("failed_probe"))?.takeIf { (it["error"] as? JsonPrimitive)?.takeIf { said -> said.isString }?.content.orEmpty().isNotBlank() } ?: return null
    val at = moment(failed.text("at")); val read = moment(usage.text("checked_at"))
    return failed.takeUnless { at != null && read != null && at < read }
}

/** When an account was last asked for its limits, whatever came of it. Null where it never was, or the server does not say. */
internal fun lastAsked(account: JsonObject?): java.time.Instant? =
    listOfNotNull(account?.child("usage")?.text("checked_at")?.let(::moment), failedSince(account)?.text("at")?.let(::moment)).maxOrNull()

private val MOMENT = Regex("""\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d+)?Z""")
private val LOCAL = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy HH:mm")
/** The moments a server names in its own words, as the clock of [zone] has them. */
internal fun inLocalTime(text: String, zone: java.time.ZoneId): String = MOMENT.replace(text) { moment(it.value)?.atZone(zone)?.format(LOCAL) ?: it.value }

private fun forgeName(one: JsonObject): String = when {
    one.text("provider") == "github_pat" -> one.text("label").let { if (it.isEmpty()) "@" + one.text("github_login") else it + " · @" + one.text("github_login") }
    one.has("installation_id") -> "GitHub App installation " + one.text("installation_id")
    else -> "Connection"
}

/**
 * The pages of the company and of the server, after the person's own. [admin] says whether the person administers
 * the server, which decides whether the pages on who may sign in are offered; Serve checks it again on every request.
 * [ago] says a moment as how long ago.
 */
/** What is asked beside the repository when one is linked to a project, from the page of either. */
internal val LINK_INPUTS = listOf(
    Input.Text("base", "Base branch", "Empty uses the repository's own."),
    Input.Choice("access", "Agents may", listOf("read_write" to "Push branches and change pull requests", "read_only" to "Look only"), "read_write"))

/**
 * Links a repository to the project [slug], as [made] says: [which] is its connection and the repository, with a
 * bar between them, and [ownBase] the repository's own base branch, used where none was typed.
 */
internal suspend fun linkRepository(client: ServeClient, company: String?, slug: String, which: String, ownBase: String, made: Map<String, String>) {
    client.run(company, "forge_project_repository_set", buildJsonObject {
        put("project", slug); put("account_id", id(which.substringBefore('|'))); put("repository_id", which.substringAfter('|'))
        put("base", made["base"].orEmpty().trim().ifEmpty { ownBase }); put("access", made["access"].orEmpty().ifEmpty { "read_write" })
    })
}

/**
 * Who may sign in to the server and what they may open: two pages for an administrator of it, which Serve checks on
 * every request. [ask] asks Serve itself with a POST of a body at a path, as Serve wants to know who asks for all that
 * is the server's own. The pages need no company, so one who works in none is shown them too; a person of a company
 * is named by number.
 */
fun accessPages(ask: suspend (String, JsonObject) -> JsonElement): List<SettingsPage> = listOf(
    SettingsPage("users", "Server", "Users", "Who can sign in to this Serve. What they can open is set under Company access.") {
        val read = ask("/api/serve/admin", JsonObject(emptyMap()))
        listOf(Section(fields = listOf(Field.Table("Users",
            read.list("users").map { user ->
                Row(user.text("id"), user.text("username"), listOfNotNull(user.text("display_name").ifEmpty { null }, user.text("email").ifEmpty { null },
                    listOfNotNull("administrator".takeIf { user.flag("is_server_admin") }, if (user.has("disabled_at")) "disabled" else "active").joinToString(" · ")))
            },
            listOf(
                RowAction("Disable or enable", confirm = "Change whether this user can sign in? Disabling signs them out everywhere.") { row ->
                    val disabled = read.list("users").firstOrNull { it.text("id") == row.id }?.has("disabled_at") == true
                    ask("/api/serve/admin/users/disabled", buildJsonObject { put("user_id", id(row.id)); put("disabled", !disabled) })
                },
                RowAction("Revoke tokens", danger = true, confirm = "Revoke every access token of this user?") { row -> ask("/api/serve/admin/tokens/revoke", buildJsonObject { put("user_id", id(row.id)) }) }),
            add = Field.Form("New user", listOf(Input.Text("username", "Signs in as"), Input.Text("display_name", "Name"), Input.Text("email", "Email (optional)"),
                Input.Text("password", "Password, 12 or more", secret = true)), submit = "Make the user") { made ->
                ask("/api/serve/admin/users", buildJsonObject {
                    put("username", made["username"].orEmpty().trim()); put("display_name", made["display_name"].orEmpty().trim()); put("password", made["password"].orEmpty())
                    made["email"]?.trim()?.takeIf { it.isNotEmpty() }?.let { put("email", it) }
                })
                null
            }))))
    },
    SettingsPage("grants", "Server", "Company access", "Which companies a user may open, and which person of the company they are in it.") {
        val read = ask("/api/serve/admin", JsonObject(emptyMap()))
        val users = read.list("users").associate { it.text("id") to it.text("username") }
        val companies = read.list("companies").associate { it.text("id") to it.text("name") }
        listOf(Section(fields = listOf(Field.Table("Access",
            read.list("grants").map { grant ->
                Row(grant.text("user_id") + "|" + grant.text("company_id"), users[grant.text("user_id")] ?: "user ${grant.text("user_id")}",
                    listOf("May open " + (companies[grant.text("company_id")] ?: grant.text("company_id")), "As person ${grant.text("staff_id")} of it"))
            },
            listOf(RowAction("Remove", danger = true, confirm = "Remove this access? The user can no longer open the company.") { row ->
                ask("/api/serve/admin/grants/revoke", buildJsonObject { put("user_id", id(row.id.substringBefore('|'))); put("company_id", row.id.substringAfter('|')) })
            }),
            add = Field.Form("Give access", listOf(
                Input.Choice("user", "User", read.list("users").filter { !it.has("disabled_at") }.map { it.text("id") to it.text("username") }),
                Input.Choice("company", "Company", companies.map { it.key to it.value }),
                Input.Text("handle", "As which person of it (their handle)")), submit = "Give access") { made ->
                ask("/api/serve/admin/grants", buildJsonObject { put("user_id", id(made["user"].orEmpty())); put("company_id", made["company"].orEmpty()); put("staff_handle", made["handle"].orEmpty().trim().removePrefix("@")) })
                null
            }))))
    },
)

internal fun companyPages(client: ServeClient, company: String?, companyName: String, admin: Boolean, ago: (String) -> String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<SettingsPage> {

    /** [claude] holds what was chosen of Claude Code's memories while the page is open. */
    fun projectShown(slug: String, name: String, claude: ClaudeMemories): SettingsPage = SettingsPage("project:$slug", "Company", name, "A project: what it is called, who leads it and where it stands.") {
        val project = client.read(company, "projects").list("projects").firstOrNull { it.text("slug") == slug } ?: throw ServeRefused("That project is no longer listed.", 404)
        // The reminder and the repositories are a manager's to read; without them the page still shows the project.
        val policy = try { client.read(company, "pr-policy?project=$slug") as? JsonObject } catch (_: ServeRefused) { null }
        val forge = try { client.read(company, "project/$slug/forge") as? JsonObject } catch (_: ServeRefused) { null }
        val state = client.read(company, "state") as? JsonObject
        val people = state.list("staff").filter { it.text("status") != "retired" }.map { it.text("handle") to it.text("display").ifEmpty { it.text("name") } }
        val lead = project.text("lead").removePrefix("@")
        buildList {
            add(Section(fields = listOf(Field.Form("About it", listOf(
                Input.Text("name", "Name", value = project.text("name")),
                Input.Choice("lead", "Led by", (if (lead.isEmpty()) listOf("" to "No one") else emptyList()) + people, lead),
                Input.Choice("status", "Status", STATUS, project.text("status")),
                Input.Choice("health", "Health", HEALTH, project.text("health")),
                Input.Text("now", "Now", "One line: where the project is at.", project.text("now")))) { made ->
                client.run(company, "project_define", buildJsonObject { put("slug", slug); for (key in listOf("name", "lead", "status", "health", "now")) made[key]?.let { put(key, it) } })
                null
            })))
            if (policy != null) add(Section("Changes", fields = listOf(Field.Form("Reminding to rebase", listOf(
                Input.Text("behind", "Remind to rebase when behind by, in commits", "Empty uses the company's number, which is ${policy.text("company")}.", policy.text("override")))) { made ->
                client.run(company, "pr_policy_set", buildJsonObject { put("project", slug); put("behind_limit", made["behind"].orEmpty().trim().toIntOrNull()?.let(::JsonPrimitive) ?: JsonNull) })
                null
            })))
            if (forge != null) {
                val accounts = forge.list("accounts")
                // The repositories a project can be linked to: every one a live connection reaches.
                val reachable = accounts.filter { it.text("state") != "disconnected" }.flatMap { account ->
                    account.list("repositories").map { repo -> Triple(account.text("id") + "|" + repo.text("id"), "${repo.text("name")} · through ${forgeName(account)}", repo.text("base")) }
                }
                val gate = forge.child("ci_gate")
                add(Section("Repositories", "The repositories the project's work lives in, each reached through a connection to GitHub.", listOf(
                    Field.Table("Linked", forge.list("repositories").map { one ->
                        Row(one.text("account_id") + "|" + one.text("repo_id"), one.text("name"), listOf("Base branch ${one.text("base")}",
                            "Through " + forgeName(accounts.firstOrNull { it.text("id") == one.text("account_id") } ?: JsonObject(emptyMap())),
                            "Agents may " + if (one.text("access") == "read_only") "look only" else "push"))
                    }, listOf(RowAction("Unlink", danger = true, confirm = "Unlink this repository from the project?") { row ->
                        client.run(company, "forge_project_repository_set", buildJsonObject { put("project", slug); put("account_id", id(row.id.substringBefore('|'))); put("repository_id", row.id.substringAfter('|')); put("base", JsonNull) })
                    }), add = if (reachable.isEmpty()) null else Field.Form("Link a repository", listOf(
                        Input.Choice("which", "Repository", reachable.map { it.first to it.second }, reachable.first().first)) + LINK_INPUTS, submit = "Link") { made ->
                        val which = made["which"].orEmpty().ifEmpty { reachable.first().first }
                        linkRepository(client, company, slug, which, reachable.first { it.first == which }.third, made)
                        null
                    }, empty = "No repository is linked."),
                    Field.Form("Waiting for checks", listOf(Input.Toggle("gate", "A change waits for its checks",
                        "A ticket of this project is not signed off until the checks GitHub runs on its pull request have passed." + if (gate?.flag("active") == false) " Checks are not being read at the moment." else "",
                        gate?.flag("enabled") == true))) { made ->
                        client.run(company, "forge_ci_policy_set", buildJsonObject { put("project", "P:$slug"); put("gate", made["gate"] == "true") })
                        null
                    })))
            }
            // What Claude Code remembers is brought in by whoever may bring one of its sessions in.
            if (state?.flag("can_import_session") == true) claude.section()?.let { add(it) }
        }
    }
    fun projectPage(slug: String, name: String): SettingsPage = projectShown(slug, name, ClaudeMemories("P:$slug", name, { path -> client.read(company, path) }, { path, body -> client.post(company, path, body) }))

    /**
     * [confirmed] holds the account as it was read after a refused check, where that reading told how the check went.
     * The page shows that very reading next: another may fail, and the refusal is no longer there to show.
     */
    fun accountShown(name: String, confirmed: java.util.concurrent.atomic.AtomicReference<JsonObject?>): SettingsPage = SettingsPage("account:$name", "Company", name, "One of the sign-ins agents run on.") {
        // Only a list that can be made out, and that leaves the account out, says that it is gone: an answer of another
        // shape, or with an entry whose name is not text or is blank, says nothing of it.
        val unread = ServeUnavailable("The list of accounts could not be read.")
        val held = confirmed.getAndSet(null)
        val listed = if (held != null) listOf(held) else ((client.read(company, "accounts") as? JsonObject)?.get("accounts") as? JsonArray ?: throw unread).map { (it as? JsonObject)?.takeIf { one -> (one["name"] as? JsonPrimitive)?.takeIf { name -> name.isString }?.content.orEmpty().isNotBlank() } ?: throw unread }
        val account = listed.firstOrNull { it.text("name") == name } ?: throw ServeRefused("That account is no longer listed.", 404)
        val usage = account.child("usage")
        // The figures stand under the time they were read. A later check that failed is told in a row of its own, with its own time.
        val read = usage?.text("checked_at")?.ifEmpty { null } ?: account.text("checked_at")
        val failed = failedSince(account)
        listOf(
            Section(fields = listOfNotNull(
                Field.Info("Maker", account.text("provider")),
                Field.Info("Signs in with", SIGN_IN[account.text("kind")] ?: account.text("kind"), account.text("value")),
                Field.Info("Limits", usage?.text("error")?.ifEmpty { null } ?: fullest(account) ?: "Not known", if (read.isEmpty()) "Never checked" else "Checked ${ago(read)}"),
                failed?.let { Field.Info("Last check failed", it.text("error"), "Tried ${ago(it.text("at"))}. The limits above are older.") },
                Field.Action("Check now", "Asks the maker again for this account's limits and models.") {
                    val before = lastAsked(account)
                    try { client.post(company, "accounts/refresh", buildJsonObject { put("name", name) }) } catch (refusal: ServeRefused) {
                        // A check that failed is told above with its time, once the server has kept it: the page shows what was
                        // read here and nothing stays beside the button. Where it keeps none, or cannot be asked, its refusal is all there is to show.
                        val kept = try { client.read(company, "accounts").list("accounts").firstOrNull { it.text("name") == name } }
                            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
                        val asked = lastAsked(kept)
                        val told = asked != null && (before == null || asked > before) && (kept?.child("usage")?.flag("ok") != true || failedSince(kept) != null)
                        if (!told) throw ServeRefused(inLocalTime(refusal.message.orEmpty(), zone), refusal.status, refusal.code)
                        confirmed.set(kept)
                    }
                },
                Field.Form("How it is used", listOf(
                    Input.Choice("default_model", "Usual model", listOf("" to "Left to the maker") + usage.list("models").filter { !it.has("alias_of") }.map { it.text("id") to it.text("name").ifEmpty { it.text("id") } },
                        account.text("default_model"), "Used when neither the person nor the role names one."),
                    Input.Text("note", "Note", value = account.text("note")),
                    Input.Toggle("disabled", "Do not start new sessions on it", account.text("disabled_reason"), account.flag("disabled")))) { made ->
                    client.run(company, "account_define", buildJsonObject {
                        put("name", name); made["default_model"]?.let { put("default_model", it) }; made["note"]?.let { put("note", it) }; made["disabled"]?.let { put("disabled", it == "true") }
                    })
                    null
                })),
            Section("Deleting it", fields = listOf(
                Field.Action("Delete this account", "Its folder and its sign-in stay on the computer. Roles that name it keep doing so until they are changed.", danger = true, confirm = "Delete $name?", leaves = true) {
                    client.run(company, "account_delete", buildJsonObject { put("name", name) })
                })))
    }
    fun accountPage(name: String): SettingsPage = accountShown(name, java.util.concurrent.atomic.AtomicReference<JsonObject?>(null))

    val ofCompany = listOf(
        SettingsPage("general", "Company", "General", "The company as a whole.") {
            val now = client.read(company, "state") as? JsonObject
            val paused = now?.has("host_paused") == true
            listOf(
                Section(fields = listOf(Field.Info("Name", companyName, "Set when the company was registered"))),
                Section("Stopping work", fields = listOf(
                    if (now?.flag("can_pause") == true) Field.Action(if (paused) "Resume every agent" else "Pause every agent",
                        if (paused) "Every agent is paused. Resuming lets them carry on from where they stopped." else "Agents finish the step they are on and wait. Nothing is lost; resume when ready.",
                        danger = !paused, confirm = if (paused) null else "Pause every agent of the company?") { client.run(company, "host_pause", buildJsonObject { put("paused", !paused) }) }
                    else Field.Info("Every agent", if (paused) "Paused" else "Running", "Changed by an administrator of the server"))))
        },
        SettingsPage("accounts", "Company", "Model accounts", "The sign-ins agents run on. A key or password is never typed here: an account names where the host finds it.") {
            listOf(Section(fields = listOf(Field.Table("Accounts",
                client.read(company, "accounts").list("accounts").map { account ->
                    Row(account.text("name"), account.text("name"), listOfNotNull(account.text("provider"), "Not in use".takeIf { account.flag("disabled") },
                        account.child("usage")?.text("error")?.ifEmpty { null } ?: fullest(account), "last check failed".takeIf { failedSince(account) != null }))
                },
                add = Field.Form("Add an account", listOf(
                    Input.Text("name", "Name"),
                    Input.Choice("provider", "Maker", listOf("claude" to "Claude", "codex" to "Codex", "gemini" to "Gemini"), "claude"),
                    Input.Choice("kind", "Signs in with", listOf("default" to "the computer's own", "config_dir" to "a profile folder", "api_key_env" to "a key in a variable"), "default"),
                    Input.Text("value", "Its folder, or the variable's name")), submit = "Add") { made ->
                    val name = shortName(made["name"].orEmpty(), "name")
                    client.run(company, "account_define", buildJsonObject {
                        put("name", name); put("provider", made["provider"].orEmpty().ifEmpty { "claude" }); put("kind", made["kind"].orEmpty().ifEmpty { "default" })
                        made["value"]?.trim()?.takeIf { it.isNotEmpty() && made["kind"] != "default" }?.let { put("value", it) }
                    })
                    // Why it could not be read, if it could not, is shown on its page.
                    try { client.post(company, "accounts/refresh", buildJsonObject { put("name", name) }) } catch (_: ServeRefused) {}
                    null
                },
                page = { row -> accountPage(row.id) }))))
        },
        SettingsPage("pulls", "Company", "Pull requests", "When the author of a pull request is reminded to rebase.") {
            val policy = client.read(company, "pr-policy") as? JsonObject
            listOf(Section(fields = listOf(Field.Form("Reminding to rebase", listOf(
                Input.Text("behind", "Remind to rebase when behind by, in commits", "0 never reminds. Empty goes back to the usual 5. A project can set its own, under Projects.", policy?.text("company").orEmpty()))) { made ->
                client.run(company, "pr_policy_set", buildJsonObject { put("behind_limit", made["behind"].orEmpty().trim().toIntOrNull()?.let(::JsonPrimitive) ?: JsonNull) })
                null
            })))
        },
        SettingsPage("projects", "Company", "Projects", "What the company is building and who leads each.") {
            listOf(Section(fields = listOf(Field.Table("Projects",
                client.read(company, "projects").list("projects").map { Row(it.text("slug"), it.text("name"), listOfNotNull(listOf(it.text("status"), it.text("now")).filter { part -> part.isNotEmpty() }.joinToString(" · ").ifEmpty { null })) },
                add = Field.Form("New project", listOf(Input.Text("name", "Name")), submit = "Make the project") { made ->
                    client.run(company, "project_define", buildJsonObject { put("slug", shortName(made["name"].orEmpty(), "name")); put("name", made["name"].orEmpty().trim()) })
                    null
                },
                page = { row -> projectPage(row.id, row.title) }))))
        },
    )

    // Who may sign in and what they may open: for an administrator of the server only.
    val ofServer = if (!admin) emptyList() else accessPages { path, body -> client.ask(path, body) }

    val updates = ServerUpdates({ path, body -> client.ask(path, body) }).page
    // The options a server was started with, where it cannot change them while it runs. They are the server's own; one
    // server gives them with a company's reads, another among what is the server's own, which [told] is where it was asked already.
    suspend fun started(told: JsonElement?): List<Section> {
        val rows = (told ?: try { client.read(company, "settings") } catch (e: ServeRefused) { if (e.status == 404) client.ask("/api/serve/settings", JsonObject(emptyMap())) else throw e }).list("rows")
        return rows.map { it.text("group") }.distinct().map { group ->
            Section(group, fields = rows.filter { it.text("group") == group }.map { row ->
                Field.Info(row.text("key"), row.text("observed").ifEmpty { row.text("default") }, listOf(row.text("description"), row.text("source"), row.text("applies")).filter { it.isNotEmpty() }.joinToString(" · "))
            })
        }
    }
    val host = SettingsPage("host", "Server", "How it was started", "The options the host and the server run with. They are set where those are started, not here.") { started(null) }
    // An administrator sees what the server runs with and may change it. That page says all the other does, and on a
    // server that takes no changes while it runs it shows what the other would.
    val running = ServerSettings({ path, body -> client.ask(path, body) }, started = { told -> if (told == null) host.load() else started(told) }).page
    return ofCompany + peoplePages(client, company, zone) + ofServer + (if (admin) listOf(updates, running) else listOf(host))
}
