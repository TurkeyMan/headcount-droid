package io.github.turkeyman.headcount.core.model

// What a chat with another company says of what was sent and of what can still be sent. A server that pairs companies
// holds what is written to a company while the two are not paired, and tells when the other company would not take a
// chat. A chat from before pairs whose company cannot be told for certain any more is never opened by pairing, and
// what waits in it is never sent, so nothing is promised there.

/** Whether the chat takes no more for good: their company refused it, or it can no longer be told which company it was with. */
val Talk.over: Boolean get() = sending == "closed" || (certain == false && sending != "open")

/** Why the chat is over, as far as it is known: the reason their company gave, or that the company cannot be told. */
val Talk.whyOver: String get() = refused ?: if (certain == false) "It can no longer be told for certain which company this chat was with." else ""

/** What stands under the messages about what was last sent to their company, until it has arrived. Null where there is nothing to say. */
val Talk.deliverySays: String? get() {
    val held = waiting?.takeIf { it > 1 } ?: 1
    val waits = if (held == 1) "Your last message waits" else "Your last $held messages wait"
    return when (delivery) {
        "queued" -> "Your last message is on its way to their company."
        "failed" -> "Your last message has not reached their company yet. Serve keeps trying; there is no need to send it again."
        "held" -> if (over) "$waits here, and pairing the companies will not send ${if (held == 1) "it" else "them"}." + (if (whyOver.isEmpty()) "" else " $whyOver")
            else "$waits here: the two companies are not paired at present. ${if (held == 1) "It is sent by itself" else "They are sent by themselves"} once a manager of each has agreed."
        "refused" -> "Not delivered. Their company did not accept this chat" + (refused?.let { ": $it" } ?: ".")
        else -> null
    }
}

/** Why nothing more can be written in the chat, or null where it can. The reason a chat is over is said once: here unless it stands under the messages. */
val Talk.shut: String? get() {
    val told = delivery == "refused" || (delivery == "held" && over)
    return when {
        over -> "This chat takes no more messages." + (if (whyOver.isEmpty() || told) "" else " $whyOver")
        sending == "apart" -> "Nothing more can be sent until a manager of each company has agreed to pair them."
        else -> null
    }
}
