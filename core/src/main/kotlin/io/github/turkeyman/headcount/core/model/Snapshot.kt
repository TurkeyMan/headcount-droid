package io.github.turkeyman.headcount.core.model

/**
 * The shared picture of a company at one moment: who is here, what they are doing and what waits on the reader.
 * Everything a list draws comes from one of these, so a list never shows two moments at once.
 */
data class Snapshot(
    val people: List<Person> = emptyList(),
    val attention: List<AttentionItem> = emptyList(),
    val decisions: List<Decision> = emptyList(),
    val chats: List<Chat> = emptyList(),
    val tickets: List<TicketSummary> = emptyList(),
    val articles: List<ArticleSummary> = emptyList(),
    val pulls: List<Pull> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val models: List<ModelInfo> = emptyList(),
    /** Those who have retired, the latest first. They stand apart from the team and report to no one. */
    val retired: List<Person> = emptyList(),
    /** How many agents work, in words, while the server can run no more and the next has to wait; else null. */
    val full: String? = null,
    /** How many tickets are blocked and agents silent; null where the company does not say. */
    val stopped: Int? = null,
    /** How many notices the reader has not read, older ones than those listed too; null where the company does not say. */
    val unreadNotices: Int? = null,
    /** Every role of the company, by its id and title: an announcement can go to all who hold one. */
    val roles: List<Pool> = emptyList(),
    /** The pools workers can be started from. */
    val pools: List<Pool> = emptyList(),
    /** The reader's own handle. */
    val me: String = "",
    /** Chats that were read here and are not among [chats], such as one that was concluded: enough to call each by its name. */
    val met: List<Chat> = emptyList(),
) {
    fun person(handle: String): Person? = people.firstOrNull { it.handle == handle } ?: retired.firstOrNull { it.handle == handle }

    /** The person a chat between the reader and one other of this company is with; null for a group or a chat with another company. */
    fun withWhom(chat: Chat): Person? = if (chat.peer || chat.members.size != 2 || me !in chat.members) null else chat.members.firstOrNull { it != me }?.let(::person)

    /** The people who report straight to [handle], in the order the company lists them. */
    fun reportsTo(handle: String): List<Person> = people.filter { it.reportsTo == handle }

    /** Everyone under [handle], at any depth, each manager ahead of their own reports. */
    fun everyoneUnder(handle: String): List<Person> = reportsTo(handle).flatMap { listOf(it) + everyoneUnder(it.handle) }

    /** What waits on the reader from one person. */
    fun waitingFrom(handle: String): List<AttentionItem> = attention.filter { it.who == handle }

    fun warmthOf(person: Person): Warmth? = if (person.kind != PersonKind.Agent) null else person.warmth ?: when (person.state) {
        AgentState.Working -> Warmth.Warm
        AgentState.NeedsInput, AgentState.Paused, AgentState.Crowded -> Warmth.Unsure
        AgentState.Stopped, AgentState.Sleeping -> Warmth.Cold
        else -> Warmth.Unknown
    }

    /** What a person runs on, or null for someone who runs on nothing known. */
    fun runsOn(person: Person): RunsOn? {
        val model = person.wakes ?: models.firstOrNull { it.name == person.model } ?: return null
        // One shown as it will wake is drawn whatever is known of the account it goes to: that may be left to a default,
        // or be one whose limits are not among those known here.
        val account = accounts.firstOrNull { it.name == person.account }
        if (account == null && person.until == null) return null
        return RunsOn(model.name, model.key, model.maker.lowercase(), model.old, person.effort?.let { it.ordinal + 1 } ?: 0,
            person.effort?.name?.lowercase(), account?.name ?: person.account, account?.fullest?.used ?: 0, person.moved)
    }

    /** A pull request by the name it has here. A bare number, as "#12" written in text, is the one pull request of that number, if there is one. */
    fun pullOf(id: String): Pull? = pulls.firstOrNull { it.id == id } ?: if (id.isNotEmpty() && id.all(Char::isDigit)) pulls.filter { it.number == id }.singleOrNull() else null

    /** What to call a pull request someone has in hand. */
    fun pullCalled(id: String): String = pullOf(id)?.label ?: pullLabel(id)

    /** What an address stands for. An address that names nothing is described as missing, never thrown on. */
    fun describe(address: Address): Described {
        val id = address.id
        when (address.kind) {
            Address.Kind.Chat -> {
                address.handle?.let { handle -> person(handle)?.let { return Described(Address.Kind.Chat, it.name, it.name, it.role, it.unread, it) } }
                (chats.firstOrNull { it.id == id } ?: met.firstOrNull { it.id == id })?.let {
                    // A chat of two is the person's own view however it was reached, by their name or by the chat's number.
                    withWhom(it)?.let { other -> return Described(Address.Kind.Chat, other.name, other.name, other.role, it.unread, other) }
                    return Described(Address.Kind.Chat, it.title, it.title, if (it.peer) "With @${it.members.firstOrNull { m -> ':' in m } ?: "someone"}, of another company" else "${it.members.size} people", it.unread) }
            }
            Address.Kind.Ticket -> tickets.firstOrNull { it.id == id }?.let { return Described(Address.Kind.Ticket, it.title, it.id, it.status) }
            Address.Kind.Pull -> (pullOf(id) ?: pullNamed(id))?.let { return Described(Address.Kind.Pull, it.title.ifEmpty { it.label }, it.label, pullWord(it.state)) }
            Address.Kind.Article -> articles.firstOrNull { it.slug == id }?.let { return Described(Address.Kind.Article, it.title, it.title, it.tags.joinToString(", ")) }
            Address.Kind.Decision -> decisions.firstOrNull { it.id == id }?.let { return Described(Address.Kind.Decision, it.question, it.id, "Decision") }
            Address.Kind.Stopped -> return Described(Address.Kind.Stopped, "Stopped work", "Stopped work", stopped?.let { if (it == 0) "Nothing is stopped" else "$it stopped" } ?: "")
            Address.Kind.Cost -> {
                val name = if (id == "all") null else if (id.startsWith("@")) person(id.drop(1))?.name ?: id else id.removePrefix("P:")
                return Described(Address.Kind.Cost, name?.let { "Cost of $it" } ?: "Cost", name?.let { "Cost of $it" } ?: "Cost", "")
            }
            Address.Kind.Notices -> return Described(Address.Kind.Notices, "Notices", "Notices", "")
            Address.Kind.Limits -> return Described(Address.Kind.Limits, "Limits over time", "Limits over time", "")
            null -> {}
        }
        return Described(null, address.key, address.key, "Not found")
    }

    /** Everything whose name or id contains [query], grouped as an interface lists it. An empty query finds nothing. */
    fun search(query: String, me: String): List<SearchGroup> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        fun has(vararg texts: String?) = texts.any { it?.contains(q, ignoreCase = true) == true }
        return listOf(
            SearchGroup("People", people.filter { it.handle != me && has(it.name, it.handle, it.role) }.map { SearchHit(Address.chatWith(it.handle), it.name, it.role) }),
            SearchGroup("Chats", chats.filter { has(it.title, it.id) }.map { SearchHit(Address.chat(it.id), it.title, it.id) }),
            SearchGroup("Tickets", tickets.filter { has(it.title, it.id) }.map { SearchHit(Address.ticket(it.id), it.title, it.id) }),
            SearchGroup("Knowledge", articles.filter { has(it.title, it.slug) || it.tags.any { tag -> has(tag) } }.map { SearchHit(Address.article(it.slug), it.title, it.tags.joinToString(", ")) }),
        ).filter { it.hits.isNotEmpty() }
    }
}

/** Something search found. [detail] is a line of its text, where it was found by what is written in it. */
data class SearchHit(val address: Address, val title: String, val hint: String, val detail: String = "")
data class SearchGroup(val title: String, val hits: List<SearchHit>)
