package billing;

import com.zaxxer.hikari.*;
import java.nio.file.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.*;
import org.springframework.scheduling.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

@SpringBootApplication

public class Main {
    public static void main(String[] args) throws Exception { var context=SpringApplication.run(Main.class,args);
        if(Boolean.getBoolean("billing.probe")){
            try(context){
                var web=(org.springframework.boot.web.server.context.WebServerApplicationContext)context;
                Path signal=Path.of(".runtime","probe-"+testId()+"-"+ProcessHandle.current().pid());
                Files.writeString(signal,Integer.toString(web.getWebServer().getPort()),StandardOpenOption.CREATE_NEW);
                for(int i=0;i<1200 && !Files.exists(Path.of(signal+".stop"));i++) Thread.sleep(100);
            }
        } }

    static String testId(){
        var id=System.getProperty("billing.testId","");
        if(!id.matches("[0-9a-f]{32}")) throw new IllegalArgumentException();
        return id;
    }
    @Bean(destroyMethod="close") Database database() throws Exception {return new Database();}
    @Bean(destroyMethod="close") HikariDataSource dataSource(Database database) {
        var config=new HikariConfig();
        config.setDataSource(database.source);
        config.setMaximumPoolSize(8);
        config.setConnectionTimeout(3000);
        return new HikariDataSource(config);
    }
    @Bean Billing billing(DataSource ds){return new Billing(ds);}
}
@RestController
@RequestMapping("/api")
class Console {
    final Billing app;
    Console(Billing app){this.app=app;}
    @GetMapping("/preview") Object preview(@RequestParam("value") int value){return app.preview(value);}
    @GetMapping("/state") Object state(){return app.state();}
    @PostMapping(value="/command",headers="X-Lab=local") Object command(@RequestBody Billing.Command c){
        if(c.action()==Billing.Action.PAID||c.action()==Billing.Action.FAILED)throw new IllegalArgumentException();
        return Map.of("applied",app.apply(c));
    }
    @PostMapping(value="/webhook",headers="X-Lab=local") Object webhook(@RequestBody Billing.Command c){
        if(c.action()!=Billing.Action.PAID&&c.action()!=Billing.Action.FAILED)throw new IllegalArgumentException();
        return Map.of("applied",app.apply(c));
    }
    @ExceptionHandler(Billing.Conflict.class) @ResponseStatus(HttpStatus.CONFLICT) void conflict(){}
    @ExceptionHandler({IllegalArgumentException.class,ArithmeticException.class}) @ResponseStatus(HttpStatus.BAD_REQUEST) void invalid(){}
}


