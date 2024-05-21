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

    

    
}
