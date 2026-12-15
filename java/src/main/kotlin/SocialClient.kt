package de.pheise.vibemarket

import kotlinx.coroutines.*
import kotlinx.coroutines.future.await
import kotlinx.coroutines.future.future
import org.json.JSONObject
import java.util.concurrent.CompletableFuture

fun interface SignedRequest {
    fun send(path: String, body: JSONObject?): CompletableFuture<JSONObject>
}
fun interface AccountLogin {
    fun authorize(issuer: String, scope: String, prompt: String): CompletableFuture<SocialClient>
}
fun interface GroupLogin {
    fun authorize(issuer: String, scope: String, prompt: String): CompletableFuture<SocialClient>
}

class SocialPage internal constructor(private val page: LibraryPage, private val scope: CoroutineScope) {
    val records get() = page.records
    val status get() = page.status
    val hasMore get() = page.hasMore
    fun next(): CompletableFuture<SocialPage?> = scope.future {
        page.next()?.let { SocialPage(it, scope) }
    }
}

class SocialLibrary internal constructor(library: PersonalLibrary, scope: CoroutineScope) {
    val did = library.did
    val memberships = SocialPage(library.memberships, scope)
    val friends = SocialPage(library.friends, scope)
    val activities = SocialPage(library.activities, scope)
}

/** Java 17 facade. Close a client to cancel its outstanding futures. */
class SocialClient private constructor(private val sdk: VibeMarket): AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    constructor(did: String, auth: SignedRequest): this(VibeMarket(did) { path,body -> auth.send(path,body).await() })
    companion object {
        @JvmStatic fun login(pds: String, identifier: String, appPassword: String): CompletableFuture<SocialClient> =
            CoroutineScope(Dispatchers.IO).future { SocialClient(VibeMarket.login(pds,identifier,appPassword)) }
        @JvmStatic fun createGroup(host: String, auth: GroupLogin): CompletableFuture<SocialClient> {
            return createAccount(host, Providers.GROUP_SCOPE, AccountLogin(auth::authorize))
        }
        @JvmStatic fun createAccount(host: String, scope: String, auth: AccountLogin): CompletableFuture<SocialClient> {
            val url = java.net.URI(host)
            require(url.scheme == "https" && url.host != null && url.userInfo == null &&
                url.query == null && url.fragment == null && url.path in listOf("", "/"))
            return auth.authorize(host,scope,"create")
        }
    }

    val did get() = sdk.did
    fun createPrivateSpace() = scope.future { sdk.createPrivateSpace() }
    fun declareGroup() = scope.future { sdk.declareGroup() }
    fun createPublicBoard() = scope.future { sdk.createPublicBoard() }
    fun publishToBoard(group: String, activity: Activity) = scope.future { sdk.publishToBoard(group,activity) }
    fun publishSpace(name: String, category: Category) = scope.future { sdk.publishSpace(name, category) }
    fun join(uri: String) = scope.future { sdk.join(uri) }
    fun leave(key: String) = scope.future { sdk.leave(key) }
    fun addFriend(did: String) = scope.future { sdk.addFriend(did) }
    fun removeFriend(key: String) = scope.future { sdk.removeFriend(key) }
    fun follow(did: String) = scope.future { sdk.follow(did) }
    fun unfollow(key: String) = scope.future { sdk.unfollow(key) }
    fun save(activity: Activity) = scope.future { sdk.save(activity) }
    fun publish(activity: Activity) = scope.future { sdk.publish(activity) }
    @JvmOverloads fun published(category: Category, cursor: String? = null) = scope.future { sdk.published(category,cursor) }
    @JvmOverloads fun activities(category: Category, cursor: String? = null) = scope.future { sdk.activities(category,cursor) }
    @JvmOverloads fun spaces(cursor: String? = null) = scope.future { sdk.spaces(cursor) }
    @JvmOverloads fun memberships(cursor: String? = null) = scope.future { sdk.memberships(cursor) }
    @JvmOverloads fun friends(cursor: String? = null) = scope.future { sdk.friends(cursor) }
    @JvmOverloads fun follows(cursor: String? = null) = scope.future { sdk.follows(cursor) }
    @JvmOverloads fun searchPeople(query: String, cursor: String? = null, index: String = Providers.PUBLIC_INDEX) =
        scope.future { sdk.searchPeople(query, cursor, index) }
    @JvmOverloads fun resolveHandle(handle: String, index: String = Providers.PUBLIC_INDEX) =
        scope.future { sdk.resolveHandle(handle, index) }
    fun findFriend(subject: String) = scope.future { sdk.findFriend(subject) }
    fun findMembership(uri: String) = scope.future { sdk.findMembership(uri) }
    fun addFriendOnce(subject: String) = scope.future { sdk.addFriendOnce(subject) }
    fun joinOnce(uri: String) = scope.future { sdk.joinOnce(uri) }
    @Deprecated("Mixed library. Use SocialVault and request memberships separately.")
    fun openLibrary(category: Category) = scope.future { SocialLibrary(sdk.openLibrary(category), scope) }
    fun portability(category: Category) = scope.future { sdk.portability(category) }
    override fun close() { scope.cancel() }
}
