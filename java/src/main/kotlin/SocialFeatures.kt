package de.pheise.vibemarket

import kotlinx.coroutines.*
import kotlinx.coroutines.future.await
import kotlinx.coroutines.future.future

class SocialFeatures(did: String, grantedScope: String, send: SignedRequest) : AutoCloseable {
    private val tasks = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = FeatureClient(did, grantedScope, Transport { path, body -> send.send(path, body).await() })
    @JvmOverloads fun request(feature: String, version: Int = 1) = tasks.future { client.request(feature, version) }
    fun redeem(id: String) = tasks.future { client.redeem(id) }
    fun deletions() = tasks.future { client.deletions() }
    fun confirmDeletion(id: String) = tasks.future { client.confirmDeletion(id) }
    override fun close() { client.close(); tasks.cancel() }
}
