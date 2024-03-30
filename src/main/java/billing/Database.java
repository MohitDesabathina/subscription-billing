package billing;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.*;
import java.nio.channels.*;
import javax.sql.DataSource;

final class Database implements AutoCloseable {
    private FileChannel channel;
    private FileLock lock;
    private EmbeddedPostgres server;
    final DataSource source;
    Database() throws Exception {
        String port=System.getenv("BILLING_PG_PORT");
        if(port!=null&&!Boolean.getBoolean("billing.probe")){
            var pg=new org.postgresql.ds.PGSimpleDataSource();
            pg.setServerNames(new String[]{"127.0.0.1"});
            pg.setPortNumbers(new int[]{Integer.parseInt(port)});
            pg.setDatabaseName("billing");
            pg.setUser("billing");
            pg.setPassword(java.util.Objects.requireNonNull(System.getenv("BILLING_PG_PASSWORD")));
            source=pg;
            return;
        }
        Path dir=Path.of(".runtime",Boolean.getBoolean("billing.probe")?"test-"+Main.testId():"data");
        Files.createDirectories(dir.getParent());
        try{
            channel=FileChannel.open(Path.of(dir+".lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
            lock=channel.tryLock();
            if(lock==null)throw new IllegalStateException("Database already in use");
            server=open(dir);
            source=server.getPostgresDatabase();
        }catch(Exception ex){ close();throw ex; }
    }
    public void close() throws Exception {
        try{if(server!=null)server.close();}
        finally{if(channel!=null)channel.close();}
    }
    static EmbeddedPostgres open(Path path) throws Exception {
        Path root=Path.of("").toAbsolutePath();
        Path alias=Path.of(System.getenv().getOrDefault("BILLING_NATIVE_ROOT",root.toString()));
        if(!Files.isSameFile(root,alias)) throw new IllegalArgumentException("Invalid native root");
        var bin=Files.createDirectories(alias.resolve(".runtime/pgbin"));
        path=alias.resolve(root.relativize(path.toAbsolutePath()));
        return EmbeddedPostgres.builder().setOverrideWorkingDirectory(bin.toFile())
            .setDataDirectory(path.toAbsolutePath()).setCleanDataDirectory(false)
            .setServerConfig("listen_addresses","127.0.0.1")
            .setServerConfig("fsync","on").setServerConfig("synchronous_commit","on")
            .setServerConfig("full_page_writes","on").start();
    }
}
