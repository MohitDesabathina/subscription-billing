package billing;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

final class Billing {
    enum Plan {
        STARTER(3100),TEAM(9300);
        final int cents;
        Plan(int cents){this.cents=cents;}
    }
    enum Action { USAGE, CHANGE, ADVANCE, PAID, FAILED }
    record Command(UUID id,Action action,@com.fasterxml.jackson.annotation.JsonProperty(required=true) int value,Long expectedVersion){
        Command(UUID id, Action action, int value) {this(id,action,value,null);}
        Command{
            if(expectedVersion!=null&&expectedVersion<0||id==null||action==null||value<0||value>1000000||
               (action!=Action.CHANGE&&value==0)||(action==Action.ADVANCE&&value>366)||
               (action==Action.CHANGE&&value>1))throw new IllegalArgumentException();
        }
    }
    static class Conflict extends RuntimeException{}
    final JdbcTemplate db;
    final TransactionTemplate tx;
    Billing(DataSource ds){
        db=new JdbcTemplate(ds);
        tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        tx.setTimeout(15);
        db.execute("""
          CREATE TABLE IF NOT EXISTS customer(
            singleton boolean PRIMARY KEY CHECK(singleton),today date NOT NULL,plan text NOT NULL,meter bigint NOT NULL);
          CREATE TABLE IF NOT EXISTS command_log(
            id uuid PRIMARY KEY,action text NOT NULL,quantity int NOT NULL,day_utc date NOT NULL);
          ALTER TABLE customer ADD COLUMN IF NOT EXISTS version bigint;
          UPDATE customer SET version=(SELECT count(*) FROM command_log) WHERE version IS NULL;
          CREATE TABLE IF NOT EXISTS document(
            id serial PRIMARY KEY,kind text NOT NULL,cents bigint NOT NULL,starts date NOT NULL,ends date NOT NULL,
            status text NOT NULL,attempts int NOT NULL DEFAULT 0,retry date,CHECK(ends>=starts));
          """);
        tx.executeWithoutResult(s->{
            if(db.update("INSERT INTO customer(singleton,today,plan,meter,version) VALUES(true,'2024-01-01','STARTER',0,0) ON CONFLICT DO NOTHING")==1)
                issue("PLAN",3100,LocalDate.of(2024,1,1),LocalDate.of(2024,2,1));
        });
    }
    void issue(String kind,long amount,LocalDate start,LocalDate end){
        db.update("INSERT INTO document(kind,cents,starts,ends,status) VALUES(?,?,?,?,?)",
            kind,amount,start,end,amount<0?"CREDIT":"OPEN");
    }
    static long prorate(long cents,int days,int total){
        return java.math.BigDecimal.valueOf(cents).multiply(java.math.BigDecimal.valueOf(days))
            .divide(java.math.BigDecimal.valueOf(total),0,java.math.RoundingMode.HALF_UP).longValueExact();
    }
    record Preview(long version, String fromPlan, String toPlan, String starts, String ends,
                   int remainingDays, int periodDays, long adjustment, long nextPlanCents,
                   long unbilledUsage, long nextInvoiceCents) {}

    Preview preview(int value) {
        return preview(db.queryForMap("SELECT * FROM customer"),value);
    }

    private static Preview preview(Map<String,Object> account, int value) {
        if(value < 0 || value >= Plan.values().length)throw new IllegalArgumentException();
        LocalDate start = date(account,"today");
        LocalDate end = start.withDayOfMonth(1).plusMonths(1);
        Plan plan = Plan.valueOf((String)account.get("plan")), next = Plan.values()[value];
        int days = (int)ChronoUnit.DAYS.between(start,end);
        long usage = Math.multiplyExact((long)account.get("meter"),5L);
        return new Preview((long)account.get("version"),plan.name(),next.name(),start.toString(),end.toString(),
                days,start.lengthOfMonth(),prorate(next.cents-plan.cents,days,start.lengthOfMonth()),
                next.cents,usage,Math.addExact(next.cents,usage));
    }

    private static LocalDate date(Map<String,Object> row,String key) {
        return ((java.sql.Date)row.get(key)).toLocalDate();
    }

    boolean apply(Command c){
        return tx.execute(s->{
            var a=db.queryForMap("SELECT * FROM customer FOR UPDATE");
            LocalDate day=((java.sql.Date)a.get("today")).toLocalDate();
            var plan=Plan.valueOf((String)a.get("plan"));
            long meter=(long)a.get("meter");
            if(db.update("INSERT INTO command_log VALUES(?,?,?,?) ON CONFLICT DO NOTHING",c.id,c.action.name(),c.value,day)==0){
                if(db.queryForList("SELECT id FROM command_log WHERE id=? AND action=? AND quantity=?",
                    c.id,c.action.name(),c.value).isEmpty())throw new Conflict();
                return false;
            }
            if(c.expectedVersion!=null && c.expectedVersion.longValue()!=(long)a.get("version"))throw new Conflict();
            switch(c.action){
                case USAGE -> meter=Math.addExact(meter,c.value);
                case CHANGE -> {
                    var next=Plan.values()[c.value];
                    if(next==plan)throw new Conflict();
                    var quote=preview(a,c.value);
                    issue(quote.adjustment<0?"CREDIT":"UPGRADE",quote.adjustment,day,LocalDate.parse(quote.ends));
                    plan=next;
                }
                case ADVANCE -> {
                    LocalDate target=day.plusDays(c.value);
                    if(target.getYear()>9998)throw new IllegalArgumentException();
                    // Jump between billing boundaries. Only the first can have unposted usage.
                    for(var boundary=day.withDayOfMonth(1).plusMonths(1);
                        !boundary.isAfter(target);boundary=boundary.plusMonths(1)){
                        if(meter>0)issue("USAGE",Math.multiplyExact(meter,5L),boundary,boundary);
                        meter=0;
                        issue("PLAN",plan.cents,boundary,boundary.plusMonths(1));
                    }
                    // Retry dates are two days apart, and only attempts 1 and 2 can still be due.
                    db.update("""
                        UPDATE document SET
                          attempts=CASE WHEN attempts>=2 OR retry+2<=? THEN 3 ELSE 2 END,
                          status=CASE WHEN attempts>=2 OR retry+2<=? THEN 'WRITTEN_OFF' ELSE 'PAST_DUE' END,
                          retry=CASE WHEN attempts>=2 OR retry+2<=? THEN NULL ELSE retry+2 END
                        WHERE status='PAST_DUE' AND retry<=?
                        """,target,target,target,target);
                    day=target;
                }
                case PAID,FAILED -> {
                    String query=c.action==Action.PAID?
                        "UPDATE document SET status='PAID',retry=NULL WHERE id=? AND status IN ('OPEN','PAST_DUE')":
                        "UPDATE document SET status='PAST_DUE',retry=(SELECT today+2 FROM customer),attempts=1 WHERE id=? AND status='OPEN'";
                    if(db.update(query,c.value)!=1)throw new Conflict();
                }
            }
            db.update("UPDATE customer SET today=?,plan=?,meter=?,version=version+1",day,plan.name(),meter);
            return true;
        });
    }
    record Aging(String label, int count, long cents) {}
    record Ledger(long paid, long open, long pastDue, long writtenOff, long credits, long exposure,
                  long unbilledUsage, String nextRetry, int retryCount, List<Aging> aging, boolean reconciled) {}

    Map<String,Object> state(){
        return tx.execute(s->{
            var account=db.queryForMap("SELECT * FROM customer FOR SHARE");
            long version=(long)account.remove("version");
            LocalDate today=date(account,"today");
            var docs=db.queryForList("""
              SELECT *,CASE WHEN ends<=?::date THEN cents ELSE
                round(cents::numeric*(?::date-starts)/nullif(ends-starts,0))::bigint END earned
              FROM document ORDER BY id DESC
              """,today,today);
            var journal=db.queryForMap("""
                SELECT count(*) AS entries,coalesce(sum(quantity) FILTER(WHERE action='USAGE'),0) AS units
                  FROM command_log
                """);
            long billed=0,earned=0,paid=0,open=0,past=0,written=0,credits=0,usage=0;
            boolean valid=version==(long)journal.get("entries");
            int[] counts=new int[4];
            long[] amounts=new long[4];
            LocalDate next=null;
            int retries=0;
            for(var d:docs){
                long cents=(long)d.get("cents"), recognized=(long)d.get("earned");
                billed=Math.addExact(billed,cents);
                earned=Math.addExact(earned,recognized);
                var start=date(d,"starts");
                var end=date(d,"ends");
                int age=Math.toIntExact(ChronoUnit.DAYS.between(start,today));
                int days=Math.toIntExact(ChronoUnit.DAYS.between(start,end));
                valid &= age>=0 && recognized==(age>=days ? cents : prorate(cents,age,days));
                String status=(String)d.get("status");
                valid &= status.equals("CREDIT")==((String)d.get("kind")).equals("CREDIT")
                        && (status.equals("CREDIT") ? cents<0 : cents>0);
                if(d.get("kind").equals("USAGE"))usage=Math.addExact(usage,cents);
                int attempts=(int)d.get("attempts");
                valid &= status.equals("PAST_DUE")== (d.get("retry")!=null);
                switch(status){
                    case "PAID" -> paid=Math.addExact(paid,cents);
                    case "OPEN" -> open=Math.addExact(open,cents);
                    case "CREDIT" -> credits=Math.subtractExact(credits,cents);
                    case "WRITTEN_OFF" -> {
                        valid &= attempts==3;
                        written=Math.addExact(written,cents);
                    }
                    case "PAST_DUE" -> {
                        past=Math.addExact(past,cents);
                        retries++;
                        if(d.get("retry")!=null){
                            var retry=date(d,"retry");
                            valid &= attempts>=1 && attempts<=2 && retry.isAfter(today);
                            if(next==null || retry.isBefore(next))next=retry;
                        }
                    }
                    default -> valid=false;
                }
                if(status.equals("OPEN") || status.equals("PAST_DUE")){
                    int b=Math.clamp(age/30,0,3);
                    counts[b]++;
                    amounts[b]=Math.addExact(amounts[b],cents);
                }
                d.replaceAll((k,v)->v instanceof java.sql.Date date?date.toLocalDate().toString():v);
            }
            long exposure=Math.addExact(open,past);
            long unbilled=Math.multiplyExact((long)account.get("meter"),5L);
            valid &= Math.addExact(usage,unbilled)==Math.multiplyExact((long)journal.get("units"),5L);
            valid &= billed==Math.subtractExact(Math.addExact(Math.addExact(paid,written),exposure),credits);
            var aging=new ArrayList<Aging>();
            String[] labels={"0-29","30-59","60-89","90+"};
            for(int i=0;i<4;i++)aging.add(new Aging(labels[i],counts[i],amounts[i]));
            var report=new Ledger(paid,open,past,written,credits,exposure,unbilled,
                    next==null?null:next.toString(),retries,List.copyOf(aging),valid);
            account.put("today",today.toString());
            return Map.of("customer",account,"documents",docs,"billed",billed,"earned",earned,
                    "deferred",Math.subtractExact(billed,earned),"version",version,"collections",report);
        });
    }
}
