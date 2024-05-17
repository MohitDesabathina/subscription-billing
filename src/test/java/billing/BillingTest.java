package billing;

import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

import static billing.Billing.*;

class BillingTest {
    static EmbeddedPostgres pg;
    static com.zaxxer.hikari.HikariDataSource pool;
    static Billing app;
    @BeforeAll static void init()throws Exception {
        pg=Database.open(Files.createTempDirectory(Path.of("target"),"test"));
        pool=new com.zaxxer.hikari.HikariDataSource();
        pool.setDataSource(pg.getPostgresDatabase());
        pool.setMaximumPoolSize(8);
        app=new Billing(pool);
    }
    @AfterAll static void end()throws Exception{
        if(pool!=null)pool.close();
        if(pg!=null)pg.close();
    }
    long count(String sql){return app.db.queryForObject(sql,Long.class);}
    @BeforeEach void reset(){
        app.db.execute("TRUNCATE command_log,document,customer RESTART IDENTITY");
        app=new Billing(pool);
    }
    Command make(Action a,int value){return new Command(UUID.randomUUID(),a,value);}
    void send(Action a,int value){app.apply(make(a,value));}
    @Test void plans(){
        send(Action.ADVANCE,10);send(Action.CHANGE,1);
        assertEquals(7300L,app.state().get("billed"));
        assertEquals(1000L,app.state().get("earned"));
        send(Action.ADVANCE,5);send(Action.CHANGE,0);
        assertEquals(-3200,count("SELECT cents FROM document WHERE kind='CREDIT'"));
        send(Action.USAGE,13);send(Action.ADVANCE,16);
        assertEquals(4165L,app.state().get("earned"));
        assertEquals(3100L,app.state().get("deferred"));
        assertEquals(0,count("SELECT meter FROM customer"));
    }
    @Test void leap(){
        send(Action.ADVANCE,59);send(Action.CHANGE,1);
        assertEquals(214,count("SELECT cents FROM document WHERE kind='UPGRADE'"));
        send(Action.ADVANCE,1);
        assertEquals(6414L,app.state().get("earned"));
        assertEquals(-1,prorate(-1,1,2));
    }
    @Test void dunning(){
        var e=make(Action.FAILED,1);
        assertTrue(app.apply(e));assertFalse(app.apply(e));
        assertThrows(Conflict.class,()->app.apply(new Command(e.id(),Action.PAID,1)));
        send(Action.ADVANCE,2);
        assertEquals(2,count("SELECT attempts FROM document"));
        send(Action.PAID,1);send(Action.ADVANCE,29);
        send(Action.FAILED,2);send(Action.ADVANCE,4);
        assertEquals(1,count("SELECT count(*) FROM document WHERE status='WRITTEN_OFF'"));
        assertThrows(Conflict.class,()->send(Action.PAID,2));
        assertEquals(1,count("SELECT count(*) FROM document WHERE status='PAID'"));
    }
    @Test void meter()throws Exception{
        try(var pool=Executors.newFixedThreadPool(8)){
            var same=make(Action.USAGE,10);
            var results=new ArrayList<Future<Boolean>>();
            for(int i=0;i<50;i++){
                var c=i%2==0?same:make(Action.USAGE,1);
                results.add(pool.submit(()->app.apply(c)));
            }
            for(var f:results)f.get();
            assertEquals(35,count("SELECT meter FROM customer"));
        }
        assertThrows(IllegalArgumentException.class,()->make(Action.ADVANCE,367));
        app.tx.executeWithoutResult(s->{send(Action.USAGE,1);s.setRollbackOnly();});
        assertEquals(35,count("SELECT meter FROM customer"));
    }
    @Test @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="full",matches="true")
    void load()throws Exception{
        app.tx.executeWithoutResult(s->{for(int i=0;i<2000;i++)send(Action.USAGE,1);});
        var rows=new ArrayList<String>();rows.add("elapsed_ns");
        for(int i=0;i<500;i++){
            long start=System.nanoTime();send(Action.USAGE,1);rows.add(Long.toString(System.nanoTime()-start));
        }
        assertEquals(2500,count("SELECT meter FROM customer"));Files.write(Path.of("target","hot.csv"),rows);
    }
}
