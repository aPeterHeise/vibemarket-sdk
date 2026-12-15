import de.pheise.vibemarket.*;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class SocialVaultTest {
    @Test void reviewBeforePublicWrite() {
        var grant = Vault.scope("running", Access.PUBLISH);
        try (var vault = new SocialVault("did:plc:test","running",Access.PUBLISH,
             "Test", "Share a run",grant,(path,body) -> CompletableFuture.completedFuture(body),
             r -> CompletableFuture.completedFuture(r.getDestination().equals("public") && r.getPreview().contains("2026-06-30")))) {
            assertThrows(CompletionException.class, () -> vault.publish(new Activity.Run(3000, 900, LocalDate.parse("2026-06-29"))).join());
            var run = new Activity.Run(5000, 1500, LocalDate.parse("2026-06-30"));
            assertEquals("5000", vault.publish(run).join().getJSONObject("record").getString("distance"));
        }
    }
}
