package de.pheise.vibemarket

import kotlinx.coroutines.*
import kotlinx.coroutines.future.await
import kotlinx.coroutines.future.future
import java.util.concurrent.CompletableFuture

fun interface Reviewer {
    fun review(request: Review): CompletableFuture<Boolean>
}

class SocialVault(
    did: String, kind: String, access: Access, operator: String, purpose: String,
    grantedScope: String, send: SignedRequest, review: Reviewer
) : AutoCloseable {
    private val tasks = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val vault = Vault(did, kind, access, operator, purpose, grantedScope,
        Transport { path, body -> send.send(path, body).await() }) { review.review(it).await() }
    val space get() = vault.space
    fun create() = tasks.future { vault.create() }
    @JvmOverloads fun list(cursor: String? = null) = tasks.future { vault.list(cursor) }
    fun save(activity: Activity) = tasks.future { vault.save(activity) }
    fun saveContact(subject: String) = tasks.future { vault.saveContact(subject) }
    fun publish(activity: Activity) = tasks.future { vault.publish(activity) }
    fun remove(rkey: String) = tasks.future { vault.remove(rkey) }
    override fun close() { vault.close(); tasks.cancel() }
}
