import de.pheise.vibemarket.*;
import org.json.JSONObject;
import org.junit.Test;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import static org.junit.Assert.*;

public class SocialTest {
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
