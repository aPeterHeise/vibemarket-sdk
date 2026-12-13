import de.pheise.vibemarket.*;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import static org.junit.jupiter.api.Assertions.*;

public class SocialTest {
    @Test public void marketplaceRecords() {
        try(var sdk = new SocialClient("did:plc:test",(path, body) -> CompletableFuture.completedFuture(body))) {
            var listing = sdk.publish(new Activity.Listing("Jacket", "Used", 1500)).join();
            assertEquals(1500, listing.getJSONObject("record").getInt("euroCents"));
            assertEquals(Category.PHOTOGRAPHY.getCollection(),
                sdk.publish(new Activity.PhotoChallenge("Night", "Find neon")).join().getString("collection"));
            assertEquals(Category.FOOTBALL.getCollection(),
                sdk.publish(new Activity.TeamFollow("Ruhr FC", "Cup")).join().getString("collection"));
        }
    }

    @Test public void library() {
        try(var sdk = new SocialClient("did:plc:test",(path, body) -> {
            assertNull(body);
            if (path.contains("getSpace"))
                return CompletableFuture.failedFuture(new VibeError(403, "Denied"));
            var page = new JSONObject().put("records", new org.json.JSONArray());
            if (!path.contains("cursor=")) page.put("cursor","a+b");
            else assertTrue(path.contains("cursor=a%2Bb"));
            return CompletableFuture.completedFuture(page);
        })) {
            var library = sdk.openLibrary(Category.RUNNING).join();
            assertEquals("did:plc:test", library.getDid());
            assertEquals(LibraryStatus.DENIED, library.getFriends().getStatus());
            assertTrue(library.getMemberships().getHasMore());
            assertFalse(library.getMemberships().next().join().getHasMore());
        }
    }

    @Test public void recover() {
        try(var sdk = new SocialClient("did:plc:test",(path, body) -> {
            assertNull(body);
            var row = new JSONObject().put("value", new JSONObject().put("community", "at://club"));
            return CompletableFuture.completedFuture(new JSONObject().append("records", row));
        })) {
            assertNull(sdk.joinOnce("at://club").join());
            assertEquals(1, sdk.portability(Category.RUNNING).join().getJSONObject("memberships").getInt("count"));
        }
    }

    @Test public void club() {
        try(var sdk = new SocialClient("did:plc:test",(path, body) ->
                CompletableFuture.completedFuture(body == null ? new JSONObject() : body))) {
            var data = sdk.publishSpace("Isar Run Club", Category.RUNNING).join();
            assertEquals("running",data.getJSONObject("record").getString("category"));
            assertThrows(CompletionException.class, () -> sdk.publish(new Activity.DateProfile("Hi","Running")).join());
            assertEquals(0,sdk.memberships().join().length());
        }
    }
}
