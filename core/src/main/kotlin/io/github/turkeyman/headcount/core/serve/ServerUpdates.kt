// The settings page that brings the server to another version. The server fetches the version and puts it beside the
// one it runs; it changes over when it is restarted. A person does both, or lets the server do both by itself. A
// version is then on trial for a minute, and the one before it comes back by itself if it fails.
package io.github.turkeyman.headcount.core.serve

import io.github.turkeyman.headcount.core.settings.Field
import io.github.turkeyman.headcount.core.settings.Input
import io.github.turkeyman.headcount.core.settings.News
import io.github.turkeyman.headcount.core.settings.Section
import io.github.turkeyman.headcount.core.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val UPDATE = "/api/serve/update"
private const val HOUR = 3_600_000L
/** How often what the page has to tell is read again while the page is shut. */
private const val NEWS_MS = 10 * 60_000L
private val NOTHING = JsonObject(emptyMap())
/** What the server does when a new version is out. */
private val MODES = listOf("install" to "Install it and restart", "tell" to "Say so here", "off" to "Do not look for one")
private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy")
private val HOUR_OF_DAY = DateTimeFormatter.ofPattern("HH:mm")
private val DAY_AND_HOUR = DateTimeFormatter.ofPattern("d MMM 'at' HH:mm")

private fun JsonObject.word(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.ifEmpty { null }
private fun JsonObject.yes(key: String): Boolean = word(key) == "true"
private fun JsonObject.part(key: String): JsonObject? = this[key] as? JsonObject
/**
 * The server answered, and not with what it runs: with something that is no JSON at all, or that does not say it. It
 * is there, so this is not the silence of a restart.
 */
private class Unread : ServeUnavailable("The server's answer could not be read.")

private fun spaced(vararg parts: String?): String = parts.filterNotNull().joinToString(" · ")

/**
 * The page "Updates". [ask] asks the server with a POST of a body at a path, and gives its answer or throws as
 * [ServeClient.ask] does. [clock] and [zone] say when and where "now" is.
 *
 * An archive of a version is not sent from a phone; that is the desk client's.
 */
class ServerUpdates(private val ask: suspend (String, JsonObject) -> JsonElement, private val clock: () -> Long = System::currentTimeMillis, private val zone: ZoneId = ZoneId.systemDefault()) {
    /** The restart a person asked for here: into which version, when, and whether the server has gone quiet since. */
    private class Restarting(val to: String?, val since: Long, var silent: Boolean = false)

    /** What the server last said. */
    private var now: JsonObject? = null
    /** The change it has not answered yet. */
    private var sending: String? = null
    private var next: Restarting? = null
    /** A version that has just passed its trial. */
    private var kept: String? = null
    /** What went wrong with the last change. */
    private var failed: String? = null
    /** Since when the server does not answer, though nobody here asked it to restart. */
    private var away: Long? = null
    private var looked = 0L
    private var asked = 0
    private var latest = 0

    /** What whoever runs the server would want to know without opening the page. */
    private val told = MutableStateFlow<String?>(null)

    val page = SettingsPage("updates", "Server", "Updates", "Which version of the server runs, and changing to another.", again = { again() }, news = News(NEWS_MS, told) { look() }) { load() }

    private fun at(iso: String?): Instant? = try { OffsetDateTime.parse(iso).toInstant() } catch (_: Exception) { null }
    private fun ago(iso: String?): String? = at(iso)?.let { Duration.between(it, Instant.ofEpochMilli(clock())) }?.let { if (it.toMinutes() < 1) "just now" else LiveCompany.words(it) + " ago" }
    /** A moment to come, as a person would say it: by the hour today, with the day otherwise. */
    private fun by(iso: String?): String? = at(iso)?.atZone(zone)?.let { then ->
        if (then.toLocalDate() == Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate()) "at " + then.format(HOUR_OF_DAY) else "on " + then.format(DAY_AND_HOUR)
    }

    /**
     * The version the server will restart into by itself. It plans that up to a minute after the version is in place,
     * and when no agent is working it restarts in the same moment, so its plan may never be seen.
     */
    private fun planned(): String? = now?.let { it.part("restart")?.word("version") ?: it.word("staged").takeIf { _ -> it.word("automatic") == "install" } }
    private fun idle(): Boolean = now?.let { it.word("doing") == null && !it.yes("trying") } == true && next == null && away == null

    /**
     * That a version waits: one the server will restart into, one that is ready, or one that is out. Nothing while a
     * version is on trial or the server is changing over, as that is not for a person to act on, and nothing of a
     * server that cannot change its version.
     */
    private fun news(): String? {
        val said = now ?: return null
        if (!said.yes("service") || said.yes("trying") || next != null || away != null) return null
        planned()?.let { return "The server will restart into version $it" }
        said.word("staged")?.let { return "Version $it of the server is ready" }
        return said.part("latest")?.takeIf { it.yes("newer") }?.word("version")?.let { "Version $it of the server is out" }
    }

    /**
     * Reads what the server says of itself again, while the page is shut. A restart is followed here as on the page,
     * so that one begun there and left is seen to its end, and a server that was to restart and says nothing is taken
     * to be doing that. Any other server that does not answer leaves what was last told standing, and so does an
     * answer that cannot be read, whatever the server was to do: it tells nothing, of a restart either.
     */
    private suspend fun look() {
        if (sending != null) return
        try { hear(shut = true) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    /** After how long the page is read again by itself, while something is under way; null when nothing is. */
    private fun again(): Long? = when {
        next != null || away != null -> 2000
        sending != null || now?.word("doing") != null -> 1000
        now?.yes("trying") == true -> 3000
        planned() != null -> 5000
        else -> null
    }

    /**
     * What the server told of itself, where it did: at the least which version runs and whether it can change it. An
     * answer without those says nothing, and what was last known stands.
     */
    private fun read(said: JsonElement): JsonObject = (said as? JsonObject)?.takeIf { told ->
        (told["version"] as? JsonPrimitive)?.takeIf { it.isString }?.content.isNullOrBlank().not() && (told["service"] as? JsonPrimitive)?.booleanOrNull != null
    } ?: throw Unread()

    /** Asks, and takes in the state the server answers with, unless a later question was answered first. */
    private suspend fun tell(path: String, body: JsonObject) {
        val mine = ++asked
        val said = read(try { ask(path, body) } catch (_: SerializationException) { throw Unread() })
        if (mine > latest) { latest = mine; heard(said) }
    }

    private fun heard(said: JsonObject) {
        // A version that was planned may be past its trial by the time the server is heard of again.
        val trial = if (now?.yes("trying") == true) now?.word("version") else if (away != null) planned() else null
        now = said
        away = null
        if (trial != null && !said.yes("trying")) kept = trial.takeIf { it == said.word("version") }
        // The restart is over once the version runs, or was given up; until then the server may still be the one that is to stop.
        next?.let { going ->
            if (said.word("staged") == null && going.to != null && (said.word("version") == going.to || said.word("rejected") == going.to)) {
                if (!said.yes("trying") && said.word("version") == going.to) kept = going.to
                next = null
            }
        }
        told.value = news()
    }

    /**
     * Reads what the server says of itself and follows a restart by it. False where it says nothing because it is
     * restarting; throws where it cannot be read for any other reason. On the page an answer that cannot be read
     * while it was to restart is waited out as silence is; with the page [shut] it is left alone. Neither changes what
     * is told, as the server is there and has not said otherwise.
     */
    private suspend fun hear(shut: Boolean = false): Boolean {
        val waiting = now != null && (sending != null || !idle() || planned() != null)
        try { tell(UPDATE, NOTHING) } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A server that was about to restart and says nothing is restarting, which is no failure of the page.
            if (!gone(e) || !waiting || (shut && e is Unread)) throw e
            next?.let { it.silent = true } ?: run { if (away == null) away = clock() }
            if (e !is Unread) told.value = news()
            return false
        }
        val said = now!!
        next?.let { going ->
            going.silent = false
            // It answers, and a minute on it is not what it was to become. Either it never restarted, or what it was to
            // restart into is no longer there, as when somebody else took that out meanwhile.
            if (clock() - going.since > UNDONE_MS) {
                next = null
                failed = if (said.word("staged") != null) "The server has not restarted. It still runs version ${said.word("version")}."
                    else "The server did not change to version ${going.to ?: "another"}. It runs version ${said.word("version")}."
                told.value = news()
            }
        }
        return true
    }

    private suspend fun load(): List<Section> {
        if (!hear()) return sections()
        val said = now!!
        // Whoever opens this wants to know what there is. A server that cannot find out says so on the page.
        if (said.yes("service") && idle() && sending == null && failed == null && said.word("staged") == null && clock() - maxOf(looked, at(said.word("checked_at"))?.toEpochMilli() ?: 0L) > HOUR) {
            looked = clock()
            change("check")
        }
        return sections()
    }

    /** Changes something, one thing at a time, and throws where that failed. */
    private suspend fun attempt(what: String, body: JsonObject) {
        sending = what
        kept = null
        failed = null
        try { tell("$UPDATE/$what", body) } finally { sending = null }
    }

    /** Changes something. What went wrong is said on the page, where the state of the server is said too. */
    private suspend fun change(what: String, body: JsonObject = NOTHING) {
        if (sending != null || next != null) return
        try { attempt(what, body) } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = if (gone(e)) "No answer came, so the server may or may not have taken this up." else e.message ?: "The server refused."
        }
    }

    /** Changes what the server does by itself. Going back to a person's hand also calls off a restart it had planned. */
    private suspend fun setMode(mode: String) {
        if (sending != null || next != null) throw IllegalStateException("Something else is under way. Try again in a moment.")
        try { attempt("automatic", buildJsonObject { put("mode", mode) }) } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (gone(e)) throw ServeUnavailable("No clear answer came, so this may have been changed. Changing it again does no harm.", e)
            throw e
        }
    }

    /** Asks for the restart. An answer may be lost with the server that gives it, which is no refusal. */
    private suspend fun restart() {
        if (sending != null || next != null) return
        val mine = Restarting(now?.word("staged"), clock())
        next = mine
        kept = null
        failed = null
        told.value = news()
        try { ask(RESTART, buildJsonObject { put("dry_run", false) }) } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (gone(e)) return
            if (next === mine) { next = null; told.value = news() }
            throw e
        }
    }

    private fun sections(): List<Section> {
        val said = now ?: return emptyList()
        val version = said.word("version").orEmpty()
        val newest = said.part("latest")
        val staged = said.word("staged")
        val trying = said.yes("trying")
        val going = next
        val left = away
        val minutes = (clock() - (going?.since ?: left ?: clock())) / 60_000
        val running = Field.Info(if (left != null) "Was running" else "Running", "Version $version",
            if (trying) "It is on trial, and kept once it has answered for a minute." + (said.word("previous")?.let { " If it fails, version $it comes back." } ?: "")
            else spaced("It has passed its trial and is kept".takeIf { kept == version }, "It is the latest".takeIf { newest?.word("version") == version }, ago(said.word("checked_at"))?.let { "Looked for a newer one $it" }))
        // Only a server run by its service can change its version; one behind the desktop app cannot.
        if (!said.yes("service")) return listOf(Section(fields = listOf(running, Field.Info("This server", "Cannot update itself", "It is not installed as a service."))))

        val top = buildList {
            add(running)
            if (going != null) add(Field.Info("Restarting into version ${going.to ?: "another"}", "Restarting…",
                if (going.silent && minutes >= 2) "No answer for $minutes minutes. It may still be bringing its databases up to date." else "Nothing else works until it is back. You can close this and come back."))
            else if (left != null) add(Field.Info("The server does not answer", "Waiting…",
                spaced(planned()?.let { "It was to restart into version $it, and may be doing that" }, "No answer for $minutes minutes".takeIf { minutes >= 2 }, "This goes on by itself once it is back")))
            else if (said.word("doing") != null) add(Field.Info(said.word("doing")!!, "Working…"))
            else {
                add(Field.Action("Look for a newer version") { change("check") })
                said.word("rejected")?.takeIf { staged == null }?.let { add(Field.Info("Given up", "Version $it", "It did not work when it was tried, so version $version came back.")) }
                (failed ?: said.word("error"))?.let { add(Field.Info("Went wrong", it)) }
                newest?.word("version")?.takeIf { !trying && newest.yes("newer") && it != staged }?.let { out ->
                    add(Field.Action("Install version $out", spaced(at(newest.word("published_at"))?.atZone(zone)?.format(DAY)?.let { "Released $it" }, "Nothing stops until you restart the server")) {
                        change("install", buildJsonObject { put("version", out) })
                    })
                }
            }
        }
        if (!idle()) return listOf(Section(fields = top))
        val byItself = planned() != null
        return listOfNotNull(
            Section(fields = top),
            staged?.let {
                Section("Version $it is ready", (if (byItself) "The server restarts into it by itself as soon as no agent is working" + (by(said.part("restart")?.word("at_latest"))?.let { late -> ", and $late at the latest" } ?: "") + "."
                    else "It runs once the server is restarted.") + " It is on trial for a minute then, and if it fails the version before it comes back by itself.",
                    listOfNotNull(
                        Field.Action(if (byItself) "Restart the server now" else "Restart the server", "Everyone is without it for a moment.", danger = true, confirm = "Restart now?", asks = { restartQuestion(ask) }) { restart() },
                        if (byItself) Field.Action("Do not restart by itself", "Restart it yourself, later. From then on the server only says when a new version is out.") { setMode("tell") } else null))
            },
            // A server that does not know of doing it by itself does not say, and is not asked.
            said.word("automatic")?.let { mode ->
                Section(fields = listOf(Field.Form("By itself", listOf(Input.Choice("automatic", "When a new version is out", MODES + listOfNotNull((mode to mode).takeIf { MODES.none { known -> known.first == mode } }), mode,
                    "The server looks every few hours. To change over it restarts, when no agent is working, or after a while if one always is. A version that fails is taken out again and not tried twice."))) { given ->
                    given["automatic"]?.takeIf { it != now?.word("automatic") }?.let { setMode(it) }
                    null
                }))
            },
            said.word("previous")?.let { before ->
                Section("Another version", fields = listOf(Field.Action("Go back to version $before", "It runs after the next restart. Your companies stay as they are now.", confirm = "Go back to version $before?") { change("back") }))
            })
    }
}
