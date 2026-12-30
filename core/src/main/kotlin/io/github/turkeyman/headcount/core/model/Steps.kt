package io.github.turkeyman.headcount.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// What one step of a session was, said so it can be read: a command run in a shell, a file read or written, an
// action taken in Headcount, a message sent to someone, a note of where the work stands or of why it stopped, or
// some other tool.

/** One named value a step was given. */
data class StepField(val name: String, val value: String)

/** What a step was. [group] is the short word a run of such steps is counted under. */
sealed interface StepIs {
    val group: String

    /** A command; [label] is what the agent said it was for, if it did, and [language] the shell it was written for: "bash" or "powershell". */
    data class Shell(val label: String, val command: String, val language: String = "bash") : StepIs { override val group get() = "shell" }
    /** A file read, written or edited; [patch] is the change where the step carried one. */
    data class File(val label: String, val paths: List<String>, val patch: String = "") : StepIs { override val group get() = label }
    /** An action in Headcount: [icon] names its family, [subject] what it is about, [gist] its first words. */
    data class Headcount(val icon: String, val label: String, val subject: String, val gist: String, val fields: List<StepField>) : StepIs { override val group get() = "Headcount" }
    /** Words sent to someone, to be shown as said. */
    data class Said(val to: String, val text: String) : StepIs { override val group get() = "message" }
    /** The note left on stopping: why in a word, and what it says. */
    data class Rest(val why: String, val text: String) : StepIs { override val group get() = "rest" }
    /** A line on where the work stands; [why] is the ticket it is about. */
    data class Status(val why: String, val text: String) : StepIs { override val group get() = "status" }
    /** A script one program writes to run several actions at once; the actions it ran follow it as steps of their own. */
    data class Script(val code: String) : StepIs { override val group get() = "script" }
    /** Anything else. [fields] is null where what it was given is not a set of named values. */
    data class Tool(override val group: String, val label: String, val gist: String, val fields: List<StepField>?) : StepIs
}

private val HEADCOUNT = Regex("^(?:mcp__)?(?:harness|headcount)(?:__\\.|__|\\.)(.+)$")
// A name with none of that in front is still Headcount's when it starts as its actions do.
private val BARE = Regex("^(?:ticket|item|review|land|conv|broadcast|ask|decision|inbox|kb|context|vault|pr|forge|worktree|staff|session|sessions|position|seat|project|status|rest|subscribe|unsubscribe|subscriptions|whoami|who_knows|org_chart|search|escalate|handover|record|events|link|milestone|expertise|tags|template|account)(?:_[a-z_]+)?$")
private val SHELL = Regex("^(?:bash|powershell|pwsh|shell|shell_command|local_shell|exec_command|container\\.exec|functions\\.(?:shell|exec_command))$", RegexOption.IGNORE_CASE)
private val POWERSHELL = Regex("powershell|pwsh", RegexOption.IGNORE_CASE)
private val FILE = mapOf("read" to "Read", "write" to "Write", "edit" to "Edit", "multiedit" to "Edit", "notebookedit" to "Edit", "view" to "Read", "read_file" to "Read", "write_file" to "Write", "replace" to "Edit")

private val NOUN = mapOf("ticket" to "ticket", "item" to "ticket item", "review" to "review", "land" to "landing", "conv" to "chat", "kb" to "article", "context" to "memory", "vault" to "vault item",
    "pr" to "pull request", "forge" to "GitHub", "worktree" to "worktree", "staff" to "worker", "session" to "session", "sessions" to "sessions", "position" to "role", "seat" to "seat",
    "project" to "project", "decision" to "decision", "record" to "record", "events" to "events", "link" to "link", "milestone" to "milestone", "expertise" to "expertise", "tags" to "tags",
    "template" to "template", "account" to "account")
private val VERB = mapOf("get" to "Read", "read" to "Read", "list" to "List", "view" to "Look at", "update" to "Update", "set" to "Set", "create" to "Create", "define" to "Define", "post" to "Post in",
    "open" to "Open", "write" to "Write", "add" to "Add", "remove" to "Remove", "delete" to "Delete", "push" to "Push", "fetch" to "Fetch", "status" to "Check", "request" to "Request",
    "submit" to "Submit", "merge" to "Merge", "comment" to "Comment on", "comments" to "Read comments on", "store" to "Store", "search" to "Search", "archive" to "Archive",
    "history" to "Read history of", "note" to "Note on", "sign" to "Sign off", "answer" to "Answer", "withdraw" to "Withdraw", "revise" to "Revise", "conclude" to "Conclude",
    "invite" to "Invite to", "edit" to "Edit", "assign" to "Assign", "hire" to "Hire", "retire" to "Retire", "restore" to "Restore", "pause" to "Pause", "end" to "End", "switch" to "Switch",
    "summary" to "Summarise", "recent" to "Read recent", "query" to "Query", "rebase" to "Rebase", "resolve" to "Resolve", "close" to "Close", "give" to "Give", "clone" to "Clone")
private val SAID = mapOf("whoami" to "Read own seat", "who_knows" to "Ask who knows", "org_chart" to "Read the org chart", "search" to "Search", "inbox" to "Read inbox", "escalate" to "Escalate",
    "subscribe" to "Follow", "unsubscribe" to "Stop following", "subscriptions" to "List what is followed", "status_update" to "Set status", "rest_note" to "Rest",
    "ask_decision" to "Ask for a decision", "ask_assistance" to "Ask for help", "broadcast_notice" to "Announce", "broadcast_wake" to "Set waking by announcements", "ticket_sign_off" to "Sign off ticket",
    "forge_op_status" to "Check GitHub operation", "pr_thread_resolve" to "Resolve pull request thread", "project_status" to "Read project status", "knowledge_query" to "Query knowledge",
    "forge_issues" to "List GitHub issues",
    // Those whose name, taken word by word, says it badly.
    "decision_list" to "List requests", "attachment_view" to "Look at image", "forge_ci_runs" to "Read CI runs", "forge_ci_artifacts" to "List CI artifacts", "forge_releases" to "List releases",
    "forge_artifact_download" to "Download from GitHub", "forge_artifact_status" to "Check GitHub read", "forge_account_stage" to "Enroll GitHub account",
    "forge_connection_set" to "Connect GitHub account", "forge_connection_clear" to "Disconnect GitHub account", "forge_project_repository_set" to "Link repository to project",
    "forge_ci_policy_set" to "Set required CI checks", "review_rebase" to "Carry review over a rebase", "land_assert_rebase" to "Vouch for a clean rebase", "record_query" to "Search records",
    "stoppages" to "List stoppages", "handover_give" to "Hand over", "session_handover" to "Ask for a handover", "staff_handover" to "Hand over an agent's work", "session_effort" to "Set effort",
    "session_interrupt" to "Interrupt session", "session_input" to "Type into session", "host_pause" to "Pause or resume all agents", "host_restart" to "Restart the host",
    "staff_list" to "List the team", "worker_spawn" to "Spawn worker", "startup_guidance_set" to "Set guidance", "startup_homes_backfill" to "Write guidance into homes", "issue_file" to "File issue",
    "code_ref_add" to "Add code reference", "code_ref_update" to "Update code reference", "code_ref_remove" to "Remove code reference", "record_command" to "Record command output",
    "command_result_view" to "Read command result", "finalisation_metadata_get" to "Read finalisation records", "finalisation_artifact_record" to "Declare finalisation artifact",
    "finalisation_plan_record" to "Propose finalisation plan", "finalisation_observation_record" to "Record finalisation observation", "vault_search" to "Search the vault")
// Which family an action belongs to, for its mark.
private val FAMILY = listOf(Regex("^(?:ticket|item|review|land|milestone)") to "tickets", Regex("^(?:decision|ask_decision)") to "decision", Regex("^(?:conv|broadcast|ask|inbox|escalate)") to "chats",
    Regex("^(?:pr|forge|worktree)") to "pull", Regex("^(?:kb|context|vault|search|who_knows|knowledge|record|tags)") to "knowledge",
    Regex("^(?:staff|session|sessions|whoami|org_chart|position|seat|handover|expertise)") to "team")
// The argument that names what an action is about, in the order they are looked for.
private val ABOUT = listOf("ticket", "conversation", "pr", "review", "decision", "article", "slug", "handle", "to", "name", "key", "operation", "query", "q")
// Actions whose point is words for someone else: these are shown as said, not as steps.
private val SPOKEN = mapOf("conv_post" to listOf("conversation"), "conv_open" to listOf("members", "title"), "broadcast_notice" to listOf("to", "position"), "ask_decision" to listOf("to", "of"),
    "ask_assistance" to listOf("to", "of"), "escalate" to listOf("to"))
private val WORDS = listOf("message", "text", "body", "question", "request", "summary")
private val PLAIN_HANDLE = Regex("^[a-z0-9][a-z0-9_-]*$")
private val PULL = Regex("/pull/(\\d+)")
private val PATCHED = Regex("^\\*\\*\\* (?:Add|Update|Delete) File: (.+)$", RegexOption.MULTILINE)
private val MCP = Regex("^mcp__(.+?)__(.+)$")

// A server may offer its actions in groups: `forge` told to take the action `pr_get`. Within its group an action goes by a
// short name, which is mostly its own name without the start they share: group to (start, those named otherwise).
private val GROUPS: Map<String, Pair<String, Map<String, String>>> = mapOf(
    "ticket" to ("ticket_" to mapOf("link" to "link_add", "templates" to "template_list", "command_result" to "command_result_view", "finalisation_get" to "finalisation_metadata_get",
        "finalisation_artifact" to "finalisation_artifact_record", "finalisation_plan" to "finalisation_plan_record", "finalisation_observation" to "finalisation_observation_record")),
    "review" to ("review_" to emptyMap()), "worktree" to ("worktree_" to emptyMap()), "vault" to ("vault_" to emptyMap()), "memory" to ("context_" to emptyMap()),
    "forge" to ("forge_" to mapOf("download" to "forge_artifact_download", "read_status" to "forge_artifact_status", "account_stage" to "forge_account_stage",
        "project_repository_set" to "forge_project_repository_set")),
    "conversation" to ("conv_" to mapOf("image" to "attachment_view")), "kb" to ("kb_" to mapOf("tags" to "tags_list", "query" to "knowledge_query")),
    "project" to ("project_" to mapOf("milestone" to "milestone_set")),
    "ask" to ("decision_" to mapOf("decision" to "ask_decision", "assistance" to "ask_assistance", "escalate" to "escalate")),
    "notices" to ("" to mapOf("events" to "events_recent", "broadcast" to "broadcast_notice")),
    "staff" to ("staff_" to mapOf("expertise" to "expertise_set", "accounts" to "account_list", "seat" to "seat_assign", "guidance_set" to "startup_guidance_set",
        "guidance_backfill" to "startup_homes_backfill")),
    "session" to ("session_" to mapOf("list" to "sessions_list", "summary" to "sessions_summary", "stoppages" to "stoppages")))
// An action may go by its own name in a group too. These are the ones BARE does not know.
private val OWN = setOf("issue_file", "code_ref_add", "code_ref_update", "code_ref_remove", "worker_spawn", "host_pause", "host_restart") + GROUPS.values.flatMap { it.second.values }

/** What a call to a group gives its action: in `args`, beside the action, or in `args` as text. */
private fun givenTo(call: JsonObject): JsonObject {
    val inner = call["args"]
    return JsonObject(call.filterKeys { it != "action" && it != "args" } + ((inner as? JsonObject) ?: inner?.words()?.let(::parsed)).orEmpty())
}
/** The own name of an action of a group. */
private fun ownName(group: String, action: String): String {
    val (start, others) = GROUPS.getValue(group)
    return others[action] ?: if (action in OWN || '_' in action && BARE.matches(action)) action else start + action
}

private fun parsed(input: String): JsonObject? = try { Json.parseToJsonElement(input) as? JsonObject } catch (_: Exception) { null }
private fun firstLine(text: String): String = text.trim().lineSequence().firstOrNull().orEmpty()
private fun JsonElement?.present(): Boolean = this != null && this !is JsonNull && !(this is JsonPrimitive && this.isString && this.content.isEmpty())
private fun JsonElement.words(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun about(value: JsonElement): String = when (value) { is JsonArray -> value.joinToString(", ") { about(it) }; is JsonPrimitive -> value.content; else -> value.toString() }
private fun shown(value: JsonElement): String = value.words() ?: value.toString()

private fun headcount(action: String, args: JsonObject?): StepIs.Headcount {
    val words = action.split("_")
    val rest = words.drop(1)
    val verb = VERB[rest.lastOrNull()] ?: VERB[rest.firstOrNull()]
    val noun = NOUN[words[0]]
    // What is listed is several: tickets, not a ticket.
    val label = SAID[action] ?: if (noun != null && verb != null) ("$verb " + (listOf(noun) + rest.dropLast(1).filter { it !in VERB }).joinToString(" ")).let { if (it.startsWith("List ") && !it.endsWith("s")) it + "s" else it }
        else action.replace('_', ' ').replaceFirstChar(Char::uppercase)
    val key = args?.let { given -> ABOUT.firstOrNull { given[it].present() } }
    val named = key?.let { args[it] }
    val subject = when {
        named == null -> ""
        key == "pr" && PULL.containsMatchIn(about(named)) -> "#" + PULL.find(about(named))!!.groupValues[1]
        key == "article" || key == "slug" -> about(named).let { if (it.startsWith("kb:")) it else "kb:$it" }
        (key == "handle" || key == "to") && PLAIN_HANDLE.matches(about(named)) -> "@" + about(named)
        else -> about(named)
    }
    val others = args?.entries.orEmpty().filter { (name, value) -> name != key && value.present() }
    return StepIs.Headcount(FAMILY.firstOrNull { it.first.containsMatchIn(action) }?.second ?: "settings", label, subject,
        firstLine(others.firstNotNullOfOrNull { it.value.words() }.orEmpty()), others.map { StepField(it.key, shown(it.value)) })
}

/** Describes a step by the name of what was called and what it was given. */
fun stepOf(name: String, input: String): StepIs {
    var args = parsed(input)
    // One program runs its actions from a script it writes; the script is code, not arguments.
    if (name == "exec" && args == null) return StepIs.Script(input)
    var known = HEADCOUNT.find(name)?.groupValues?.get(1) ?: name.takeIf { BARE.matches(it) || it in GROUPS && args?.get("action").present() }
    if (known != null) {
        val action = args?.get("action")?.words()
        if (known in GROUPS && args != null && action != null) {
            args = givenTo(args)
            if (action == "help") return headcount(known, null).copy(label = "Look up how to use", subject = listOfNotNull(known, args["action"]?.takeIf { it.present() }?.let(::about)).joinToString(" "))
            known = ownName(known, action)
        }
        val text = args?.get("text")?.words()
        if (known == "status_update" && text != null) return StepIs.Status(args["ticket"]?.takeIf { it.present() }?.let(::about).orEmpty(), text)
        if (known == "rest_note" && args != null) return StepIs.Rest(
            listOf(args["category"]?.let(::about).orEmpty().replace('-', ' '), args["on"]?.takeIf { it.present() }?.let { "on " + about(it) }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" "),
            args["reason"]?.takeIf { it.present() }?.let(::about).orEmpty())
        val spoken = SPOKEN[known]
        val words = if (args != null && spoken != null) WORDS.firstNotNullOfOrNull { key -> args[key]?.words()?.takeIf { it.isNotBlank() } } else null
        if (words != null) return StepIs.Said(spoken!!.firstNotNullOfOrNull { key -> args!![key]?.takeIf { it.present() } }?.let(::about)?.ifEmpty { null } ?: "everyone", words)
        return headcount(known, args)
    }
    if (SHELL.matches(name)) {
        val given = if (args != null) args["command"] ?: args["cmd"] ?: args["script"] else null
        val parts = (given as? JsonArray)?.map(::about)
        // A program asked to run one line of a shell gives the shell, a switch, then the line.
        val command = if (parts != null) (if (parts.size >= 3 && parts[parts.size - 2].startsWith("-")) parts.last() else parts.joinToString(" ")) else if (args != null) given?.let(::about).orEmpty() else input
        val language = if (POWERSHELL.containsMatchIn(name) || POWERSHELL.containsMatchIn(parts?.firstOrNull().orEmpty())) "powershell" else "bash"
        return StepIs.Shell(args?.get("description")?.words().orEmpty(), command.trim(), language)
    }
    val file = FILE[name.lowercase().removePrefix("functions.")]
    if (file != null) {
        val path = if (args != null) (args["file_path"] ?: args["path"] ?: args["notebook_path"] ?: args["filename"])?.words() else input.trim().takeIf { Regex("^\\S+$").matches(it) }
        if (!path.isNullOrEmpty()) return StepIs.File(file, listOf(path))
    }
    if (name.endsWith("apply_patch")) {
        val text = if (args != null) (args["input"] ?: args["patch"])?.let(::about).orEmpty() else input
        val paths = PATCHED.findAll(text).map { it.groupValues[1].trim() }.toList()
        if (paths.isNotEmpty()) return StepIs.File("Edit", paths, text)
    }
    val tool = MCP.find(name)
    return StepIs.Tool(tool?.groupValues?.get(2) ?: name, if (tool != null) "${tool.groupValues[2].replace('_', ' ')} · ${tool.groupValues[1].replace('_', ' ')}" else name,
        firstLine(if (args != null) args.values.firstNotNullOfOrNull { it.words() } ?: input else input), args?.entries?.map { StepField(it.key, shown(it.value)) })
}

/** What a part of a command is, for the colour it is given. */
enum class ShellPart { Plain, Command, Text, Variable, Flag, Operator, Comment }

/** One part of a command as written, with what it is. */
data class ShellToken(val text: String, val part: ShellPart)

private val SHELL_WORD = Regex("""\s*(?:#[^\n]*|"(?:\\.|[^"\\])*"?|'[^']*'?|\$\{[^}]*\}|\$[\w?!@*#]+|\$\(|&&|\|\||[|;]|\d?>>?(?:&\d)?|<<-?\s*['"]?\w+['"]?|(?<=\s|^)--?[A-Za-z][\w-]*|[^\s"'$|;&<>()]+|.)""")
private val SHELL_OPERATOR = Regex("""&&|\|\||[|;]|\d?>>?(?:&\d)?|<<.*""")
private val SHELL_STAGE = Regex("""&&|\|\||[|;]""")
private val SHELL_FLAG = Regex("""^--?[A-Za-z]""")
private val SHELL_PROGRAM = Regex("""[\w./\\~:-]+""")
private val SHELL_SET = Regex("""^\w+=""")
private val SHELL_GOES_ON = Regex("""[\\`]\s*$""")

/**
 * A command cut into its parts for colouring, with no character lost: a comment, a string, a variable, an operator,
 * a flag, the program a line or a stage of a pipe starts with, and the rest. [language] is "bash" or "powershell".
 */
fun shellTokens(command: String, language: String = "bash"): List<ShellToken> {
    val out = mutableListOf<ShellToken>()
    // Whether the next word is where a program would stand: at the start, after a pipe or a joining mark, or on a new line.
    var starts = true
    var at = 0
    while (at < command.length) {
        val match = SHELL_WORD.find(command, at)?.takeIf { it.range.first == at } ?: break
        at = match.range.last + 1
        val word = match.value.trimStart()
        val space = match.value.dropLast(word.length)
        if (space.isNotEmpty()) {
            // A line that ends in a backslash, or a backtick in PowerShell, goes on in the next.
            if ('\n' in space && !SHELL_GOES_ON.containsMatchIn(out.lastOrNull()?.text.orEmpty())) starts = true
            out += ShellToken(space, ShellPart.Plain)
        }
        if (word.isEmpty()) continue
        val last = out.lastOrNull()
        val sets = SHELL_SET.containsMatchIn(word)
        val part = when {
            word[0] == '#' && (language == "powershell" || last == null || last.text.last().isWhitespace() || last.part == ShellPart.Operator) -> ShellPart.Comment
            word[0] == '"' || word[0] == '\'' -> ShellPart.Text
            word[0] == '$' -> ShellPart.Variable
            SHELL_OPERATOR.matches(word) -> ShellPart.Operator
            SHELL_FLAG.containsMatchIn(word) && !starts -> ShellPart.Flag
            starts && SHELL_PROGRAM.matches(word) && !sets -> ShellPart.Command
            else -> ShellPart.Plain
        }
        out += ShellToken(word, part)
        if (part == ShellPart.Operator && SHELL_STAGE.matches(word)) starts = true
        // A variable set before the program leaves the program still to come.
        else if (part != ShellPart.Comment && !(sets && starts)) starts = false
    }
    if (at < command.length) out += ShellToken(command.substring(at), ShellPart.Plain)
    return out
}
