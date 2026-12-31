package billing;

import static billing.Billing.*;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.*;

class CollectionTest {
    static EmbeddedPostgres pg;
    static Billing app;
    @BeforeAll static void init() throws Exception {
        pg=Database.open(Files.createTempDirectory(Path.of("target"),"collection"));
        app=new Billing(pg.getPostgresDatabase());
    }
    @AfterAll static void finish() throws Exception {
        if(pg!=null)pg.close();
    }
    @BeforeEach void reset(){
        app.db.execute("TRUNCATE command_log,document,customer RESTART IDENTITY");
        app=new Billing(pg.getPostgresDatabase());
    }

    void send(Action action,int value){
        assertTrue(app.apply(new Command(UUID.randomUUID(),action,value)));
    }
    Ledger ledger(){return (Ledger)app.state().get("collections");}

    @Test void previewIsReadOnlyAndVersionBound(){
        send(Action.ADVANCE,59);
        send(Action.USAGE,7);
        var before=app.state();
        var quote=app.preview(1);
        assertEquals(1,quote.remainingDays());
        assertEquals(29,quote.periodDays());
        assertEquals(214,quote.adjustment());
        assertEquals(9335,quote.nextInvoiceCents());
        assertEquals(before,app.state());
        var apply=new Command(UUID.randomUUID(),Action.CHANGE,1,quote.version());
        assertTrue(app.apply(apply));
        assertFalse(app.apply(apply));
        assertEquals(-214,app.preview(0).adjustment());
        assertThrows(Conflict.class,()->app.apply(new Command(UUID.randomUUID(),Action.CHANGE,0,quote.version())));
        assertEquals(3L,app.state().get("version"));
        assertTrue(ledger().reconciled());
        assertThrows(IllegalArgumentException.class,()->app.preview(2));
    }

    @Test void collectionWindowsAndCreditSeparation(){
        send(Action.CHANGE,1);
        send(Action.CHANGE,0);
        send(Action.FAILED,1);
        send(Action.USAGE,10);
        var first=ledger();
        assertEquals(6200,first.credits());
        assertEquals(9300,first.exposure());
        assertEquals(50,first.unbilledUsage());
        assertEquals("2024-01-03",first.nextRetry());
        send(Action.ADVANCE,3);
        assertEquals("2024-01-05",ledger().nextRetry());
        send(Action.PAID,1);
        send(Action.ADVANCE,27);
        assertEquals(3100,ledger().paid());
        assertNull(ledger().nextRetry());
        assertEquals(6200,ledger().aging().get(1).cents());
        send(Action.ADVANCE,1);
        assertEquals(9350,ledger().exposure());
        assertEquals(0,ledger().unbilledUsage());
        assertTrue(ledger().reconciled());
        app.db.update("UPDATE customer SET meter=1");
        assertFalse(ledger().reconciled());
    }

    @Test void fullLeapYearInOneAdvance(){
        send(Action.FAILED,1);
        send(Action.USAGE,10);
        send(Action.ADVANCE,366);
        var ledger=ledger();
        assertEquals(3100,ledger.writtenOff());
        assertEquals(0,ledger.retryCount());
        assertEquals(12*3100+50,ledger.exposure());
        assertEquals(ledger.exposure(),ledger.aging().stream().mapToLong(Aging::cents).sum());
        assertEquals(13,ledger.aging().stream().mapToInt(Aging::count).sum());
        assertEquals(12*3100L+50,app.state().get("earned"));
        assertEquals(3100L,app.state().get("deferred"));
        assertTrue(ledger.reconciled());
    }

    @Test void exportRetrySnapshotsForIndependentReconciliation() throws Exception {
        send(Action.FAILED, 1);
        var first = app.state();
        assertEquals("2024-01-03", ledger().nextRetry());
        send(Action.ADVANCE, 2);
        var second = app.state();
        assertEquals("2024-01-05", ledger().nextRetry());
        send(Action.ADVANCE, 2);
        assertEquals(3100, ledger().writtenOff());

        // Use the same state objects as GET /api/state so the Python check sees real field types.
        var mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        Files.writeString(Path.of("target", "retry-snapshots.json"),
                mapper.writeValueAsString(List.of(first, second, app.state())));
    }
}
