package io.github.turkeyman.headcount.core

import io.github.turkeyman.headcount.core.model.Address
import io.github.turkeyman.headcount.core.model.Turn
import io.github.turkeyman.headcount.core.model.Stoppages
import io.github.turkeyman.headcount.core.model.Cost
import io.github.turkeyman.headcount.core.model.Notice
import io.github.turkeyman.headcount.core.model.Fullness
import io.github.turkeyman.headcount.core.model.AgentContext
import io.github.turkeyman.headcount.core.model.Article
import io.github.turkeyman.headcount.core.model.ArticleChange
import io.github.turkeyman.headcount.core.model.ArticleVersion
import io.github.turkeyman.headcount.core.model.LogEntry
import io.github.turkeyman.headcount.core.model.Memory
import io.github.turkeyman.headcount.core.model.MemoryText
import io.github.turkeyman.headcount.core.model.Message
import io.github.turkeyman.headcount.core.settings.SettingsPage
import io.github.turkeyman.headcount.core.model.Picture
import io.github.turkeyman.headcount.core.model.Talk
import io.github.turkeyman.headcount.core.model.Person
import io.github.turkeyman.headcount.core.model.PullTold
import io.github.turkeyman.headcount.core.model.Running
import io.github.turkeyman.headcount.core.model.SessionRecord
import io.github.turkeyman.headcount.core.model.Snapshot
import io.github.turkeyman.headcount.core.model.TicketDetail
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * One signed-in person working in one company. An interface is given one of these and asks it for everything;
 * it never knows whether the answers come from a Serve or from the sample company.
 *
 * Reads are flows that stay current while collected. Changes suspend until the company has taken them, and throw
 * when it refuses. A change whose outcome was never learned must not be sent again by the caller.
 */
interface Company {
    val name: String
    val me: Person

    /** True for a company that is made up and saves nothing; an interface says so on screen. */
    val isSample: Boolean

    val snapshot: StateFlow<Snapshot>

    /** Why [snapshot] is not current, in words for the person; null while it is. */
    val trouble: StateFlow<String?>

    /** A conversation, kept current. While it is collected the conversation counts as being read, so nothing in it is unread. */
    fun talk(address: Address): Flow<Talk>

    /** The posts of a conversation around one of them, for a post older than those [talk] gives. */
    suspend fun talkAround(address: Address, post: String): List<Message>

    /**
     * One of an agent's sessions as it ran, oldest first: [chosen] by its id, else the one in progress, else the
     * latest. Null where the agent has never run.
     */
    fun session(handle: String, chosen: String? = null): Flow<SessionRecord?>

    /** An earlier session of an agent, read once: it has ended, so it is not followed. */
    suspend fun sessionRead(handle: String, id: String): SessionRecord

    /** What an agent has done lately, newest first: tickets moved, progress noted, where and why it stopped. */
    fun activity(handle: String): Flow<List<LogEntry>>

    /** How an agent is prompted and what it can remember. */
    fun context(handle: String): Flow<AgentContext>

    /** The whole of one memory from an agent's context. */
    suspend fun memory(memory: Memory): MemoryText

    /** The names of the memories of the owner the company knows as [owner]. */
    suspend fun memoryNames(owner: String): List<String>

    /**
     * Writes a memory down for the owner the company knows as [owner], under [key]; [summary] is its one line. [was]
     * is the [MemoryText.at] it was read with, or null where there is to be none of that name yet. Where that is no
     * longer so the company refuses, with the code "VERSION_CHANGED"; an older one does not look.
     */
    suspend fun remember(owner: String, key: String, text: String, summary: String, was: String?)

    /** Deletes a memory. */
    suspend fun forget(memory: Memory)

    /** Types [text] straight into an agent's live session; refused when it has none. */
    suspend fun tell(handle: String, text: String)

    /** The bytes of an image attached to a message, by its id such as "A-12"; null when it cannot be had. */
    suspend fun image(id: String): ByteArray?

    /** What an agent runs on and what it could be moved to. */
    suspend fun running(handle: String): Running

    /**
     * Carries out a choice made from [from]: a live session takes it from its next turn, by a direct swap or, with
     * [handover], through a fresh session started from the agent's brief; without a session it is saved for the next.
     * A null [effort] leaves the effort to the model.
     */
    suspend fun runOn(handle: String, from: Running, account: String, model: String, effort: String?, handover: Boolean)

    /** Withdraws what [Running.queued] says is waiting to happen to the agent's session. */
    suspend fun cancelQueued(handle: String)

    suspend fun ticket(id: String): TicketDetail?

    /** Making and changing tickets, for the forms in Tickets.kt. */
    val ticketWork: TicketWork

    /** All that was kept of what a run on a ticket wrote, by the run's id. */
    suspend fun proofLog(run: String): String

    /** The picture taken of a run on a ticket; null when it cannot be had. */
    suspend fun proofPicture(run: String): ByteArray?

    /**
     * What the server tells of a pull request beyond its state. GitHub is asked each time, which takes a moment and can
     * be refused: so only when its view opens or the reader asks [again], never on a timer. A view opened twice within
     * two minutes is told what the first was. What it says of the title and state is kept, so the lists show it too.
     */
    suspend fun readPull(id: String, again: Boolean = false): PullTold

    suspend fun article(slug: String, version: Int? = null): Article?

    /** The versions of an article, newest first: the first is the article as it is now. */
    suspend fun articleVersions(slug: String): List<ArticleVersion>

    /**
     * Writes an article: a new one where [slug] is null, else what [change] names of that one. Gives its name.
     * [expected] is the [Article.version] it was read at; where it is at another by now the company refuses, with the
     * code "VERSION_CHANGED". An older one does not look.
     */
    suspend fun writeArticle(slug: String?, change: ArticleChange, expected: Int?): String

    /** Puts an article away: it no longer turns up in lists and searches. Changing it brings it back. */
    suspend fun archiveArticle(slug: String)

    /**
     * Looks through every article, chat and ticket of the company for [text], and through what was said in the chats
     * the reader may read; a word that starts with # is a tag. Tells what it has found as it finds it, and stops
     * looking when it is no longer collected.
     */
    fun search(text: String): Flow<Further>

    /** Says [text] in a conversation, with any [pictures]. A first message to a person opens their chat. */
    suspend fun post(address: Address, text: String, pictures: List<Picture> = emptyList())

    /** What can be done with a chat besides talking in it, for the forms in Chats.kt. */
    val chatWork: ChatWork

    /** The reader's chats that were concluded, a page at a time: the first, or the one that begins at [after]. */
    suspend fun concluded(after: String? = null): ChatPage

    /**
     * The form that adds an agent with a job of its own, or null where the reader is not offered that here. [first]
     * greets a reader whose company has no agent yet.
     */
    fun hire(first: Boolean = false): HireForm? = null

    /** The pages of settings this person may open, in the order they are listed. */
    fun settings(): List<SettingsPage>

    /** Whether the reader can change how many agents may work at once, on the settings page "running". False where that is not known. */
    suspend fun mayRaise(): Boolean = false

    /** The turn [handle] is in, or null, as often as that changes. */
    fun turn(handle: String): Flow<Turn?>

    /**
     * Stops [turn] at once, maybe midway through a step, and no later one. The agent is not paused: it carries on
     * with its next message. Returns once the company has taken it up; whether the turn then ended by that or by
     * itself is not known.
     */
    suspend fun stop(turn: Turn)

    /** Whether [turn] is being stopped, or asked to be, here or elsewhere. One the company took up stays so until that turn has ended. */
    fun isStopping(turn: Turn): Boolean

    /**
     * Lets the session of one its provider stopped go on from where it was, and gives what the company says of that.
     * Nothing that was said to the agent is changed. Throws [IllegalStateException] where it has no session to go on with.
     */
    suspend fun goOn(handle: String): String

    /** Pauses an agent, or lets it carry on. [now] stops a turn that has not ended by itself. */
    suspend fun pause(handle: String, paused: Boolean, now: Boolean = false)

    /** Where work is stopped and why agents stopped, as it is now. */
    suspend fun stoppages(): Stoppages

    /** What was sent to the reader, the newest first: as many as the company lists, read or not. Reading them marks nothing. */
    suspend fun notices(): List<Notice>

    /** Marks every notice as read. */
    suspend fun readNotices()

    /** Tells many at once. One of [recipients] is "@handle", "@[role]" or "#T-1" for those who follow that ticket; [delivery] is when agents see it. */
    suspend fun announce(message: String, recipients: List<String>, delivery: String, ticket: String?)

    /** What work has cost in the last [span] ("1h", "24h", "7d", "30d" or "all"): of "all" the company, "P:web", "@riley", "T-12" or "S-7". */
    suspend fun cost(of: String, span: String): Cost

    /** How full the limits of the account called [account] were each time they reset. */
    suspend fun fullness(account: String): Fullness

    /** The same of accounts that were deleted, which are known by their names alone. */
    suspend fun goneAccounts(): List<Fullness>

    /** Moving work between people, for the forms in Turns.kt. */
    val teamWork: TeamWork

    /** Retires an agent for good. The company refuses while they have work in hand, and says what. */
    suspend fun retire(handle: String)

    /** Brings back one who has retired, to their pool, without starting a turn. */
    suspend fun restore(handle: String)

    /** Deletes an agent and their records, retiring them first. Gives what could not be removed or found, to be dealt with by hand. */
    suspend fun remove(handle: String): List<String>

    /** Answers a decision with one of its choices and an optional note. */
    suspend fun answer(decision: String, choice: Int, note: String)

    /** Records that the reader has seen what is new at [address]. Opening a view does not do this by itself. */
    suspend fun markRead(address: Address)
}
