// What the device keeps for one person in one company is kept under a name that says whose it is.
package io.github.turkeyman.headcount.core.serve

object KeptFor {
    /**
     * What the read marks, unsent text and unsaved settings of one person in one company are kept under.
     *
     * A server that says which server it is, with a company that says what it is known by for good, is named by
     * those: the same company is then the same wherever the server is reached, and another server at the same address
     * is another. [user] is the account on that server.
     *
     * A server too old to say is named by its address and the company's ID, as everything was before. What was kept
     * so stays where it is when the server at that address later says which it is: an address alone does not say that
     * it is the same server, so the two are never taken for one.
     */
    fun key(origin: String, server: String?, user: String, company: CompanyEntry): String =
        if (server != null && company.uid != null) "server:$server:$user:${company.uid}" else "$origin:$user:${company.id}"
}
