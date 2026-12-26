// The settings of a person and a company on a Serve. Each page reads what it shows when it is opened and saves through
// the same calls the rest of the app uses, so what Serve refuses is said by Serve.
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
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val WATCH_KIND = linkedMapOf("ticket" to "a ticket", "conversation" to "a chat", "kb_article" to "an article", "project" to "a project", "tag" to "a tag", "staff" to "a person",
    "event_type" to "a kind of event", "forge_repo" to "a repository")
private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy")

private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()
private fun JsonObject.flag(key: String): Boolean = text(key).let { it == "true" || it == "1" }
private fun JsonElement?.list(key: String): List<JsonObject> = ((this as? JsonArray) ?: (this as? JsonObject)?.get(key) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

/**
 * The pages for the person signed in and the company [company] on [client]'s Serve; [companyName] is how the
 * company is spoken of. [now] and [zone] say when "now" is, for what is told as a day or as how long ago.
 */
fun liveSettings(client: ServeClient, company: String?, companyName: String, admin: Boolean = false, now: () -> Instant = Instant::now, zone: ZoneId = ZoneId.systemDefault()): List<SettingsPage> {
    fun at(iso: String): Instant? = try { OffsetDateTime.parse(iso).toInstant() } catch (_: Exception) { null }
    fun day(iso: String): String = at(iso)?.atZone(zone)?.format(DAY).orEmpty()
    fun ago(iso: String): String = at(iso)?.let { LiveCompany.words(Duration.between(it, now())) + " ago" } ?: "never"

    return listOf(
        SettingsPage("browsers", "Personal", "Signed-in browsers and apps", "Everywhere you are signed in. Signing one out ends it there at once.") {
            val read = client.ask("/api/auth/sessions").obj()
            val current = read?.text("current")
            listOf(Section(fields = listOf(Field.Table("Browsers and apps",
                read.list("sessions").map { one ->
                    Row(one.text("id"), one.text("device").ifEmpty { "A browser" } + if (one.text("id") == current) " (this one)" else "",
                        listOfNotNull("Signed in ${day(one.text("created_at"))}", "Last used ${ago(one.text("last_seen_at"))}",
                            "Remembered until ${day(one.text("expires_at"))}".takeIf { one.flag("remembered") }))
                },
                actions = listOf(RowAction("Sign out", danger = true, confirm = "Sign this one out?") { row ->
                    client.ask("/api/auth/sessions/revoke", buildJsonObject { put("session_id", row.id.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(row.id)) })
                })))))
        },
        // Notices about a person's own tickets and chats come without asking. A watch adds something else to follow.
        SettingsPage("following", "Personal", "Following", "You are told about your own tickets and chats without asking. These are what you follow besides.") {
            val watches = client.query(company, "subscriptions").list("subscriptions")
            listOf(Section(fields = listOf(Field.Table("What you follow",
                watches.map { one ->
                    Row(one.text("id"), one.text("target"), listOfNotNull(WATCH_KIND[one.text("target_type")] ?: one.text("target_type"),
                        listOfNotNull(one.text("project").ifEmpty { null }, "not yet assigned".takeIf { one.flag("unassigned_only") }).joinToString(", ").ifEmpty { null }?.let { "Only $it" }))
                },
                actions = listOf(RowAction("Stop following") { row -> client.run(company, "unsubscribe", buildJsonObject { put("id", row.id.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(row.id)) }) }),
                add = Field.Form("Follow something", listOf(
                    Input.Choice("target_type", "Kind", WATCH_KIND.map { it.key to it.value }, "ticket"),
                    Input.Text("target", "What", "A ticket as T-12, a chat as C-5, an article as kb:its-name, a project as P:its-name, a person as @handle, a kind of event as ticket.created, a repository as owner/name.")),
                    submit = "Follow") { made ->
                    client.run(company, "subscribe", buildJsonObject { put("target_type", made["target_type"].orEmpty().ifEmpty { "ticket" }); put("target", made["target"].orEmpty().trim()) })
                    null
                },
                empty = "You follow nothing besides your own."))))
        },
        SettingsPage("tokens", "Personal", "Access tokens", "A token lets a script act as you. It is shown once, when it is made, and cannot be read again.") {
            val read = client.ask("/api/auth/tokens")
            val companies = read.list("companies").associate { it.text("id") to it.text("name") }
            listOf(Section(fields = listOf(Field.Table("Your tokens",
                read.list("tokens").filter { it.text("revoked_at").isEmpty() }.map { one ->
                    val where = (one["company_ids"] as? JsonArray)?.joinToString(", ") { id -> (id as? JsonPrimitive)?.content?.let { companies[it] ?: it }.orEmpty() } ?: "every company you can open"
                    Row(one.text("id"), one.text("label"), listOf(
                        "May " + (if (one.text("scope") == "read") "read" else "read and write") + " in $where",
                        "Starts ${one.text("prefix")}…",
                        "Expires " + one.text("expires_at").let { if (it.isEmpty()) "never" else day(it) } + " · last used " + one.text("last_used_at").let { if (it.isEmpty()) "never" else ago(it) }))
                },
                actions = listOf(RowAction("Revoke", danger = true, confirm = "Revoke this token? Whatever uses it stops working.") { row ->
                    client.ask("/api/auth/tokens/revoke", buildJsonObject { put("token_id", row.id.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(row.id)) })
                }),
                add = Field.Form("New token", listOf(
                    Input.Text("label", "Name"),
                    Input.Choice("scope", "May", listOf("read" to "read", "read_write" to "read and write"), "read"),
                    Input.Choice("where", "In", listOfNotNull("" to "every company you can open", company?.let { it to "only $companyName" }), ""),
                    Input.Choice("days", "Expires", listOf("30" to "in 30 days", "90" to "in 90 days", "365" to "in a year", "" to "never"), "30")),
                    submit = "Make the token", about = "Copy the token when it is shown. It is not shown again.") { made ->
                    val reply = client.ask("/api/auth/tokens", buildJsonObject {
                        put("label", made["label"].orEmpty()); put("scope", made["scope"].orEmpty().ifEmpty { "read" })
                        made["where"]?.takeIf { it.isNotEmpty() }?.let { only -> put("company_ids", buildJsonArray { add(JsonPrimitive(only)) }) }
                        made["days"]?.toLongOrNull()?.let { put("expires_at", now().plus(Duration.ofDays(it)).toString()) }
                    })
                    reply.obj()?.text("token")
                },
                empty = "You have no tokens."))))
        },
    ) + companyPages(client, company, companyName, admin, ::ago, zone)
}
