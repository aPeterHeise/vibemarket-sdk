import de.pheise.vibemarket.*;
import org.junit.jupiter.api.Test;
import org.json.JSONObject;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class SocialFeaturesTest {
    @Test void managed() {
        var id = "a".repeat(43);
        try (var client = new SocialFeatures("did:plc:test","atproto",(path, body) -> {
            assertEquals("/vibe/features", path);
            assertEquals("runs.import", body.getString("feature"));
            return CompletableFuture.completedFuture(new JSONObject().put("v",1)
                .put("did","did:plc:test").put("status","pending").put("id",id).put("expiresAt",123L));
        })) {
            assertEquals(id,client.request("runs.import").join().getString("id"));
        }
    }
}
