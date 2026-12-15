import java.time.LocalDate;
import java.util.List;

public class LogisticsSnapshotDecisionTest {
    public static void main(String[] args) {
        LocalDate date = LocalDate.of(2026, 10, 23);
        LogisticsSnapshotService.NightlyManifest manifest = new LogisticsSnapshotService.NightlyManifest(
                List.of(new LogisticsSnapshotService.ShipmentEvent("S-100", "delivered"),
                        new LogisticsSnapshotService.ShipmentEvent("S-101", "exception")),
                List.of(new LogisticsSnapshotService.ProofOfDelivery("S-100", "proof/S-100.pdf")),
                List.of(new LogisticsSnapshotService.ExceptionCase("S-101", "address review")));
        LogisticsSnapshotService.SnapshotDecision result = LogisticsSnapshotService.decide(manifest, date);
        check(result.publish(), "events should produce a snapshot");
        check(result.key().equals("snapshots/2026-10-23.json"), "date should determine the object key");
        check(result.payload().contains("proof/S-100.pdf"), "proof-of-delivery key should be retained");
        check(result.payload().contains("address review"), "exception reason should be retained");
        LogisticsSnapshotService.SnapshotDecision empty = LogisticsSnapshotService.decide(
                new LogisticsSnapshotService.NightlyManifest(List.of(), List.of(), List.of()), date);
        check(!empty.publish(), "an empty ledger should not publish");
        System.out.println("snapshot decision test passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
