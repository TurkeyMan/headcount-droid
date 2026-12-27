// The settings of the company's roles and people, its connections to GitHub, and the standing text and review criteria
// that are set at three levels: the company's, a project's and a role's.
//
// Where the web client edits a list of values in a table of its own, a phone takes the list as lines of text, one to a
// line. A level is a part of the page; a project or a role is opened on a page of its own from its row.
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
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()
private fun JsonObject.flag(key: String): Boolean = text(key).let { it == "true" || it == "1" }
private fun JsonObject.has(key: String): Boolean = this[key].let { it != null && it !is JsonNull }
private fun JsonElement?.list(key: String): List<JsonObject> = ((this as? JsonArray) ?: (this as? JsonObject)?.get(key) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
private fun JsonObject.child(key: String): JsonObject? = this[key] as? JsonObject
private fun JsonObject.words(key: String): List<String> = (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
private fun id(text: String): JsonPrimitive = text.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(text)
private fun lines(text: String?): List<String> = text.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }

private val MAY = mapOf("read_only" to "look only", "read_write" to "may push")
private const val CRITERIA_HELP = "Each starts on a line of its own with its short name and a colon, then what the reviewer checks, which may run over more lines. A short name is lower-case letters, digits and hyphens."
private val CRITERION = Regex("^([a-z0-9][a-z0-9-]*):\\s*(.*)$")

/** Review criteria as text: each starts with "short-name: " and runs until the next that does. */
private fun criteriaText(of: JsonObject?, key: String = "criteria"): String = of.list(key).joinToString("\n") { it.text("id") + ": " + it.text("text") }

/**
 * Review criteria read back from text. A line that starts with a short name and a colon begins a criterion; any other
 * line belongs to the one before it, so what is checked can run over several lines and hold colons of its own.
 * Text before the first short name is refused, with words for the person.
 */
internal fun criteriaOf(text: String?): JsonArray {
    val found = mutableListOf<Pair<String, StringBuilder>>()
    for (line in text.orEmpty().lines()) {
        val start = CRITERION.find(line)
        if (start != null) found += start.groupValues[1] to StringBuilder(start.groupValues[2])
        else if (found.isNotEmpty()) found.last().second.append('\n').append(line)
        else if (line.isNotBlank()) throw IllegalArgumentException("Start with a short name and a colon, such as \"clear-text: \". \"${line.trim().take(40)}\" has none.")
    }
    return buildJsonArray {
        for ((name, words) in found) {
            val said = words.toString().trim()
            if (said.isEmpty()) throw IllegalArgumentException("Say what \"$name\" checks.")
            add(buildJsonObject { put("id", name); put("text", said) })
        }
    }
}
private fun forgeName(one: JsonObject): String = when {
    one.text("provider") == "github_pat" -> one.text("label").let { if (it.isEmpty()) "@" + one.text("github_login") else it + " · @" + one.text("github_login") }
    one.has("installation_id") -> "GitHub App installation " + one.text("installation_id")
    else -> "Connection"
}
private fun reaches(one: JsonObject): String = one.list("repositories").size.let { if (it == 0) "no repositories" else if (it == 1) "1 repository" else "$it repositories" }

/** The day a role is held until, where it is not held for good. */
private val UNTIL = Input.Text("until", "Until, if not for good", "A day, as 2027-01-31. Left empty, it is for good.")

/** The end of [day] in [zone] as Serve takes it, or null for no day. Throws where [day] is not one. */
internal fun lasting(day: String?, zone: java.time.ZoneId): String? {
    val said = day.orEmpty().trim().ifEmpty { return null }
    val parsed = try { java.time.LocalDate.parse(said) } catch (_: java.time.format.DateTimeParseException) { throw IllegalArgumentException("Give the day as 2027-01-31, or leave it empty.") }
    return parsed.atTime(23, 59, 59).atZone(zone).toInstant().toString()
}

/** What keeps [role] from being deleted, or null: those who hold it, or else the roles of [all] that answer to it. */
internal fun heldBy(role: JsonObject, all: List<JsonObject>): String? {
    val holders = role.words("occupants")
    val under = all.filter { it.text("reports_to") == role.text("slug") }.map { it.text("title") }
    return if (holders.isNotEmpty()) "First take it from everyone who holds it: ${holders.joinToString(", ")}." else if (under.isNotEmpty()) "First let ${under.joinToString(", ")} answer to another role." else null
}

/** What can become of waiting work when a role's account runs out, as the company names each and as it is said. */
private val RUN_OUT = listOf("off" to "Wait for the account", "swap" to "Move the session to another of these", "handover" to "Start afresh on another, from a brief")

/** The pages of roles, people, GitHub, guidance and review criteria. A day is the day of [zone]. */
internal fun peoplePages(client: ServeClient, company: String?, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<SettingsPage> {
    suspend fun roles(): List<JsonObject> = client.read(company, "positions").list("positions")
    suspend fun staff(): List<JsonObject> = (client.read(company, "state") as? JsonObject).list("staff").filter { it.text("status") != "retired" }
    suspend fun give(handle: String, role: String, until: String?) {
        client.run(company, "seat_assign", buildJsonObject { put("handle", handle); put("position", role); lasting(until, zone)?.let { put("until", it) } })
    }
    suspend fun take(handle: String, role: String) { client.run(company, "seat_assign", buildJsonObject { put("handle", handle); put("position", role); put("remove", true) }) }
    val takeAway = "Take this role from them?"

    fun rolePage(slug: String, title: String): SettingsPage = SettingsPage("role:$slug", "Company", title, "A role: what it is for, who it answers to and what its holders are told.") {
        val all = roles()
        val role = all.firstOrNull { it.text("slug") == slug } ?: throw ServeRefused("That role is no longer listed.", 404)
        val holders = role.words("occupants").map { it.removePrefix("@") }
        val others = staff().filter { it.text("handle") !in holders }.map { it.text("handle") to "${it.text("display").ifEmpty { it.text("name") }} (@${it.text("handle")})" }
        val held = heldBy(role, all)
        // The accounts say which models there are to add. Where they cannot be read, none is offered, and that is said.
        val accounts = try { offeredAccounts(client.read(company, "accounts")) } catch (e: ServeRefused) { null } catch (e: ServeUnavailable) { null }
        // What becomes of waiting work when the role's account runs out. A role that says nothing of it waits.
        val out = role.text("exhaustion_migration").ifEmpty { "off" }
        // Which role this is, as the company numbers them. Without it a delete could fall on another that has come to have its name.
        val number = (role["id"] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull()?.takeIf { it > 0 }
        listOf(
            Section(fields = listOf(
                Field.Form("The role", listOf(
                    Input.Text("title", "Title", value = role.text("title")),
                    Input.Choice("reports_to", "Answers to", listOf("" to "No one") + all.filter { it.text("slug") != slug }.map { it.text("slug") to it.text("title") }, role.text("reports_to")),
                    Input.Toggle("can_manage", "May manage", "Hire, assign, change roles and settle what the company decides.", role.flag("can_manage")),
                    Input.Toggle("cross_company_send", "May write to other companies", "Its agents may open a chat with one person of another company on this Serve, and reply in it. Reading what arrives needs no leave.", role.flag("cross_company_send")))) { made ->
                    client.run(company, "position_define", buildJsonObject {
                        put("slug", slug); made["title"]?.let { put("title", it.trim()) }; made["reports_to"]?.let { put("reports_to", it) }
                        made["can_manage"]?.let { put("can_manage", it == "true") }; made["cross_company_send"]?.let { put("cross_company_send", it == "true") }
                    })
                    null
                },
                Field.Table("Held by", holders.map { Row(it, "@$it") }, empty = "Vacant.",
                    actions = listOf(RowAction("Take away", danger = true, confirm = takeAway) { row -> take(row.id, slug) }),
                    // Where everyone holds it already there is no one to give it to, and that is said in place of the form.
                    add = if (others.isEmpty()) null else Field.Form("Give it to someone", listOf(Input.Choice("handle", "Who", others, others.first().first), UNTIL), submit = "Give") { made ->
                        give(made["handle"].orEmpty().ifEmpty { others.first().first }, slug, made["until"])
                        null
                    },
                    more = listOf(Field.Form("Add a person", listOf(Input.Text("name", "Name"), Input.Choice("kind", "Is", listOf("agent" to "an agent", "human" to "a person"), "agent")), submit = "Add") { made ->
                        client.run(company, "staff_hire", buildJsonObject { put("handle", shortName(made["name"].orEmpty(), "name")); put("name", made["name"].orEmpty().trim()); put("kind", made["kind"].orEmpty().ifEmpty { "agent" }); put("position", slug) })
                        null
                    }))) + listOfNotNull(if (others.isEmpty()) Field.Info("Give it to someone", "Everyone has this role.") else null)),
            Section("What it does", fields = listOf(Field.Form("What its holders are told", listOf(
                Input.Text("description", "Answerable for", "One or two sentences. Others read this to know who to ask.", role.text("description"), long = true),
                Input.Text("role_prompt", "Standing guidance", "Given to every holder before their first turn.", role.text("role_prompt"), long = true))) { made ->
                client.run(company, "position_define", buildJsonObject { put("slug", slug); made["description"]?.let { put("description", it) }; made["role_prompt"]?.let { put("role_prompt", it) } })
                null
            })),
            Section("What its holders run on", "A new session of this role starts on one of these that has room. With none listed, each account offers its usual model. A person's own choice, made from their badge, comes first.",
                roleModels(role, accounts) { change -> client.run(company, "position_define", JsonObject(mapOf<String, JsonElement>("slug" to JsonPrimitive(slug)) + change)) } + listOf(
                    Field.Form("When its account runs out", listOf(Input.Choice("exhaustion_migration", "Work that is waiting", RUN_OUT + listOfNotNull((out to out).takeIf { RUN_OUT.none { known -> known.first == out } }), out,
                        "What happens to work that is waiting."))) { made ->
                        made["exhaustion_migration"]?.takeIf { it != out }?.let { client.run(company, "position_define", buildJsonObject { put("slug", slug); put("exhaustion_migration", it) }) }
                        null
                    })),
            roleReach(role) { change -> client.run(company, "position_define", JsonObject(mapOf<String, JsonElement>("slug" to JsonPrimitive(slug)) + change)) },
            Section("Copying and deleting", fields = listOf(
                Field.Form("Copy this role", listOf(Input.Text("name", "Title", value = role.text("title") + " (copy)")), submit = "Copy",
                    about = "The copy has the same settings, and neither its holders nor its memories. Folders are copied only by a person, and shell access only by one who may give it.",
                    shut = true, opens = { made -> made["name"].orEmpty().let { rolePage(shortName(it, "title"), it.trim()) } }) { made ->
                    client.run(company, "position_clone", buildJsonObject { put("source", slug); put("slug", shortName(made["name"].orEmpty(), "title")); put("title", made["name"].orEmpty().trim()) })
                    null
                },
                // One that somebody holds, or that another answers to, says what stands in the way and cannot be deleted.
                if (held != null) Field.Info("Delete this role", held)
                else if (number == null) Field.Info("Delete this role", "Not from here", "This server does not say which role this is, so it cannot be told from another of its name")
                else Field.Action("Delete this role", "Those who held it, their sessions and tickets stay on record.", danger = true, confirm = "Delete ${role.text("title")} for good?", leaves = true) {
                    // Only the role that was shown is deleted, not another that has come to have its name.
                    client.run(company, "position_delete", buildJsonObject { put("slug", slug); put("expected_position_id", number) })
                })))
    }

    fun personPage(handle: String, name: String): SettingsPage = SettingsPage("person:$handle", "Company", name, "One of the company: what is said of them, and for an agent what it may use.") {
        val person = client.read(company, "staff/$handle") as? JsonObject ?: throw ServeRefused("That person is no longer listed.", 404)
        // The folders are Serve's to show: it keeps them from anyone but a person who manages, and only an agent has any.
        val folders = if (person.text("kind") != "agent") null else try { client.read(company, "staff/$handle/workdirs") as? JsonObject } catch (_: ServeRefused) { null }
        val own = person.list("positions")
        val rest = roles().filter { role -> own.none { it.text("slug") == role.text("slug") } }.map { it.text("slug") to it.text("title") }
        buildList {
            add(Section(fields = listOfNotNull(
                Field.Table("Roles", own.map { Row(it.text("slug"), it.text("title")) }, empty = "None.",
                    actions = listOf(RowAction("Take away", danger = true, confirm = takeAway) { row -> take(handle, row.id) }),
                    add = if (rest.isEmpty()) null else Field.Form("Give a role", listOf(Input.Choice("position", "Role", rest, rest.first().first), UNTIL), submit = "Give") { made ->
                        give(handle, made["position"].orEmpty().ifEmpty { rest.first().first }, made["until"])
                        null
                    }),
                if (rest.isEmpty()) Field.Info("Give a role", "${person.text("name")} has every role.") else null,
                Field.Form("What is said of them", listOf(
                    Input.Text("name", "Name", value = person.text("name")),
                    Input.Text("expertise", "Knows about", "Words others can search to find who to ask, with commas between.", person.words("expertise").joinToString(", ")),
                    Input.Text("persona", "Manner", "How they come across. Added to their prompt.", person.text("persona"), long = true))) { made ->
                    client.run(company, "staff_set", buildJsonObject {
                        put("handle", handle); made["name"]?.let { put("name", it.trim()) }; made["persona"]?.let { put("persona", it) }
                        made["expertise"]?.let { said -> put("expertise", buildJsonArray { said.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(JsonPrimitive(it)) } }) }
                    })
                    null
                })))
            agentReach(person) { change -> client.run(company, "staff_set", JsonObject(mapOf<String, JsonElement>("handle" to JsonPrimitive(handle)) + change)) }?.let { add(it) }
            if (folders != null) {
                val gone = folders.words("configured").filter { it !in folders.words("available") }
                add(Section("Folders it may use", "Beside its own folder, and those its role, project and tickets give it. It may read and change what is in them, from its next turn on.",
                    listOf(Field.Form("Full paths", listOf(Input.Text("folders", "Folders, one to a line",
                        "On the computer the server runs on." + if (gone.isEmpty()) "" else " Not found now, and so not given: " + gone.joinToString(", "), folders.words("configured").joinToString("\n"), long = true))) { made ->
                        client.post(company, "staff/$handle/workdirs", buildJsonObject { put("folders", buildJsonArray { lines(made["folders"]).forEach { add(JsonPrimitive(it)) } }); folders["version"]?.let { put("version", it) } })
                        null
                    })))
            }
        }
    }

    fun connectionPage(key: String, title: String): SettingsPage = SettingsPage("forge:$key", "Company", title, "One connection to GitHub.") {
        val one = (client.read(company, "forge/accounts") as? JsonObject).list("accounts").firstOrNull { it.text("id") == key } ?: throw ServeRefused("That connection is no longer listed.", 404)
        val token = one.text("provider") == "github_pat"
        val live = one.text("state") != "disconnected"
        val at = buildJsonObject { put("account_id", id(key)); one["generation"]?.let { put("expected_generation", it) } }
        // What it reaches is listed with the project each repository is for, so the links of every project are read.
        // Those of a project that cannot be read are said to be so, and not taken for none.
        val reached = if (live) one.list("repositories") else emptyList()
        val projects = if (reached.isEmpty()) emptyList() else client.read(company, "projects").list("projects")
        // Refused, not answered, or answered with something that holds no list of links: each leaves that project unread, and the rest are shown.
        val links = projects.associate { project ->
            project.text("slug") to try { ((client.read(company, "project/${project.text("slug")}/forge") as? JsonObject)?.get("repositories") as? JsonArray)?.mapNotNull { it as? JsonObject } }
                catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        }
        fun linkedTo(repo: JsonObject): String {
            val named = projects.filter { project -> links[project.text("slug")]?.any { it.text("account_id") == key && it.text("repo_id") == repo.text("id") } == true }.map { it.text("name") }
            val unread = projects.filter { links[it.text("slug")] == null }.map { it.text("name") }
            return listOfNotNull(named.joinToString(", ").ifEmpty { null }, if (unread.isEmpty()) null else "could not read " + unread.joinToString(", ")).joinToString(" · ").ifEmpty { "none yet" }
        }
        buildList {
            add(Section(fields = buildList {
                add(Field.Info("State", one.text("state"), one.text("detail")))
                if (token && live) {
                    add(Field.Info("Reaches", reaches(one)))
                    add(Field.Action("Read the repositories again", "After the token was given more or fewer repositories on GitHub.") { client.post(company, "forge/token/refresh", at) })
                    add(Field.Form("What agents may do", listOf(Input.Choice("access", "Agents may", listOf("read_only" to "Look only", "read_write" to "Push branches and change pull requests"), one.text("access").ifEmpty { "read_only" },
                        "With look only, a person pushes and opens pull requests. Pushes never reach the base branch."))) { made ->
                        client.post(company, "forge/token/access", JsonObject(at + ("access" to JsonPrimitive(made["access"].orEmpty().ifEmpty { "read_only" }))))
                        null
                    })
                }
            }))
            if (reached.isNotEmpty()) add(Section("Repositories", "A ticket's agents work on the repositories of its project.", listOfNotNull(
                Field.Table("For which project", reached.map { repo -> Row(repo.text("id"), repo.text("name"), listOf("Project: " + linkedTo(repo))) },
                    add = if (projects.isEmpty()) null else Field.Form("Link to a project", listOf(
                        Input.Choice("which", "Repository", reached.map { it.text("id") to it.text("name") }, reached.first().text("id")),
                        Input.Choice("project", "Project", projects.map { it.text("slug") to it.text("name") }, projects.first().text("slug"))) + LINK_INPUTS, submit = "Link") { made ->
                        val which = made["which"].orEmpty().ifEmpty { reached.first().text("id") }
                        linkRepository(client, company, made["project"].orEmpty().ifEmpty { projects.first().text("slug") }, "$key|$which", reached.first { it.text("id") == which }.text("base"), made)
                        null
                    }),
                if (projects.isEmpty()) Field.Info("Link to a project", "To link one, make a project first, under Projects.") else null)))
            if (live) add(Section("Disconnecting", fields = listOf(Field.Action("Disconnect", "Tickets waiting on its checks wait until it is back.", danger = true, confirm = "Disconnect this connection to GitHub?") {
                if (token) client.post(company, "forge/token/disconnect", at) else client.run(company, "forge_connection_clear", at)
            })))
        }
    }

    return listOf(
        SettingsPage("roles", "Company", "Roles", "What each role is for, who it answers to and what its holders are told.") {
            val all = roles()
            listOf(Section(fields = listOf(Field.Table("Roles",
                all.map { role -> Row(role.text("slug"), role.text("title"), listOf(listOfNotNull("a pool of workers".takeIf { role.text("kind") == "worker" }, role.words("occupants").joinToString(", ").ifEmpty { "vacant" }).joinToString(" · "))) },
                add = Field.Form("New role", listOf(
                    Input.Text("name", "Title"),
                    Input.Choice("kind", "Is", listOf("standing" to "held by named people", "worker" to "a pool agents are added to"), "standing"),
                    Input.Choice("reports_to", "Answers to", listOf("" to "No one") + all.map { it.text("slug") to it.text("title") }, "")), submit = "Make the role") { made ->
                    // Making a role of a name there is already would change that role. One that is listed is refused here, and
                    // one made since the list was read by the company, which is told that there is to be none of this name yet.
                    // A server that does not look at that makes the role as before.
                    val slug = shortName(made["name"].orEmpty(), "title")
                    val taken = "There is a role called that already."
                    if (all.any { it.text("slug") == slug }) throw IllegalStateException(taken)
                    try {
                        client.run(company, "position_define", buildJsonObject {
                            put("slug", slug); put("title", made["name"].orEmpty().trim()); put("kind", made["kind"].orEmpty().ifEmpty { "standing" })
                            made["reports_to"]?.takeIf { it.isNotEmpty() }?.let { put("reports_to", it) }
                            put("expected_model_choices_version", "")
                        })
                    } catch (e: ServeRefused) { throw if (e.code == "VERSION_CHANGED") IllegalStateException(taken) else e }
                    null
                },
                page = { row -> rolePage(row.id, row.title) }))))
        },
        SettingsPage("people", "Company", "People", "Everyone in the company. What an agent runs on is changed from its heading, not here.") {
            listOf(Section(fields = listOf(Field.Table("People",
                staff().map { p -> Row(p.text("handle"), p.text("display").ifEmpty { p.text("name") }, listOf(p.list("positions").joinToString(", ") { it.text("title") }.ifEmpty { "No role" } + " · @" + p.text("handle"))) },
                page = { row -> personPage(row.id, row.title) }))))
        },
        // A connection to GitHub is a token a person pasted, or an installation of the company's GitHub App. The App is
        // installed from a page Serve itself serves in a browser, as GitHub sends the person back to that address.
        SettingsPage("github", "Company", "GitHub", "How the company reaches its repositories. Agents push branches and change pull requests only through a connection that allows it.") {
            val forge = client.read(company, "forge/accounts") as? JsonObject
            listOf(Section(fields = listOf(Field.Table("Connections",
                forge.list("accounts").map { one -> Row(one.text("id"), forgeName(one), listOf(listOfNotNull(one.text("state"), reaches(one).takeIf { one.text("provider") == "github_pat" }, MAY[one.text("access")]).joinToString(" · "))) },
                add = if (forge?.flag("can_use_token") != true) null else Field.Form("Connect with a token", listOf(
                    Input.Text("token", "Token", "A fine-grained token from GitHub, for the repositories to link. It needs to read Contents, Pull requests, Checks and Metadata; to let agents push, Contents and Pull requests need read and write.", secret = true),
                    Input.Text("label", "Called")), submit = "Connect") { made ->
                    client.post(company, "forge/token/connect", buildJsonObject { put("token", made["token"].orEmpty().trim()); put("label", made["label"].orEmpty().trim()) })
                    null
                },
                empty = "The company is not connected to GitHub.",
                page = { row -> connectionPage(row.id, row.title) }))))
        },
        SettingsPage("guidance", "Company", "Guidance", "Standing text an agent is given before its first turn, in this order: the company's, then its project's, then its role's.") {
            val guidance = client.read(company, "company-guidance") as? JsonObject
            val own = guidance?.child("company")
            val all = roles()
            val projects = client.read(company, "projects").list("projects")
            // An older Serve keeps a project's guidance but does not give it to be read; then it is not offered to be written over unseen.
            val ofProjects = (guidance?.get("projects") as? JsonArray)?.mapNotNull { it as? JsonObject }
            listOf(
                Section("Company", if (guidance?.flag("exists") == true) "Given to everyone." else "Nothing is saved yet. Saving it for the first time also turns on the startup templates kept in the company's repositories.",
                    listOf(Field.Form("The company's", listOf(
                        Input.Text("name", "Heading", "What the text is called in an agent's prompt.", own?.text("name").orEmpty()),
                        Input.Text("text", "Text", value = own?.text("text").orEmpty(), long = true))) { made ->
                        client.run(company, "startup_guidance_set", buildJsonObject { put("company", buildJsonObject { put("name", made["name"].orEmpty()); put("text", made["text"].orEmpty()) }) })
                        null
                    })),
                Section("Project", "Then, to everyone working on one project.", listOf(
                    if (ofProjects == null) Field.Info("A project's", "Not shown", "This Serve does not give a project's guidance to be read")
                    else Field.Table("Projects", projects.map { p -> Row(p.text("slug"), p.text("name"), listOf(if (ofProjects.firstOrNull { it.text("slug") == p.text("slug") }?.text("text").isNullOrBlank()) "None of its own" else "Has its own")) },
                        empty = "The company has no projects.",
                        page = { row ->
                            SettingsPage("guidance:project:${row.id}", "Company", "Guidance for ${row.title}", "Given to everyone working on this project, after the company's.") {
                                val now = (client.read(company, "company-guidance") as? JsonObject).list("projects").firstOrNull { it.text("slug") == row.id }
                                listOf(Section(fields = listOf(Field.Form("The project's", listOf(Input.Text("text", "Text", "Empty clears it.", now?.text("text").orEmpty(), long = true))) { made ->
                                    client.run(company, "startup_guidance_set", buildJsonObject { put("projects", buildJsonArray { add(buildJsonObject { put("slug", row.id); put("text", made["text"].orEmpty()) }) }) })
                                    null
                                })))
                            }
                        }))),
                Section("Role", "Then, to every holder of one role. The same text as on the role's own page.", listOf(
                    Field.Table("Roles", all.map { role -> Row(role.text("slug"), role.text("title"), listOf(if (role.text("role_prompt").isBlank()) "None of its own" else "Has its own")) },
                        page = { row -> rolePage(row.id, row.title) }))))
        },
        SettingsPage("review", "Company", "Review criteria", "What a review checks, in this order: the company's criteria, then the project's, then those of the role of whoever did the work.") {
            val review = client.read(company, "review-criteria") as? JsonObject
            fun level(kind: String, what: String, about: String): Field {
                // An older Serve has no criteria for a role; then the level says so.
                if (review?.get(kind) !is JsonArray) return Field.Info("A $what's", "Not offered", "This Serve has no review criteria for a $what")
                return Field.Table(if (kind == "projects") "Projects" else "Roles",
                    review.list(kind).map { one -> Row(one.text("slug"), one.text("name").ifEmpty { one.text("title") }, listOf(one.list("criteria").size.let { if (it == 0) "None of its own" else if (it == 1) "1 criterion" else "$it criteria" })) },
                    page = { row ->
                        SettingsPage("review:$kind:${row.id}", "Company", "Criteria for ${row.title}", about) {
                            val now = (client.read(company, "review-criteria") as? JsonObject).list(kind).firstOrNull { it.text("slug") == row.id }
                            listOf(Section(fields = listOf(Field.Form("Criteria", listOf(Input.Text("criteria", "Criteria", CRITERIA_HELP, criteriaText(now), long = true))) { made ->
                                client.run(company, "startup_guidance_set", buildJsonObject { put("review_criteria", buildJsonObject { put(kind, buildJsonArray { add(buildJsonObject { put("slug", row.id); put("criteria", criteriaOf(made["criteria"])) }) }) }) })
                                null
                            })))
                        }
                    })
            }
            listOf(
                Section("Company", "Checked in every review.", listOf(Field.Form("The company's", listOf(Input.Text("criteria", "Criteria", CRITERIA_HELP, criteriaText(review, "company"), long = true))) { made ->
                    client.run(company, "startup_guidance_set", buildJsonObject { put("review_criteria", buildJsonObject { put("company", criteriaOf(made["criteria"])) }) })
                    null
                })),
                Section("Project", "Then, in a review of one project.", listOf(level("projects", "project", "Checked in a review of this project, after the company's."))),
                Section("Role", "Then, in a review of work done in one role.", listOf(level("roles", "role", "Checked in a review of work done in this role, after the company's and the project's."))))
        },
    )
}
