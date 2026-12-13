import de.pheise.vibemarket.*;
import org.junit.jupiter.api.Test;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class SocialVaultTest {
    @Test void reviewBeforePublicWrite() {
        var grant = Vault.scope("music", Access.PUBLISH);
        try (var vault = new SocialVault("did:plc:test","music",Access.PUBLISH,
             "Test", "Share a song",grant,(path,body) -> CompletableFuture.completedFuture(body),
             r -> CompletableFuture.completedFuture(r.getDestination().equals("public") && r.getPreview().contains("Track")))) {
            assertThrows(CompletionException.class, () -> vault.publish(new Activity.Song("No","Other")).join());
            assertEquals("Track",vault.publish(new Activity.Song("Example","Track")).join().getJSONObject("record").getString("track"));
        }
    }
}
