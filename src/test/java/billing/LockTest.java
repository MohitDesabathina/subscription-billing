package billing;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LockTest {
    @Test void refusesBusyDataDirectory() throws Exception {
        String id=UUID.randomUUID().toString().replace("-","");
        Path dir=Path.of(".runtime","test-"+id);
        System.setProperty("billing.probe","true");
        System.setProperty("billing.testId",id);
        try(var channel=FileChannel.open(Path.of(dir+".lock"),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            var lock=channel.lock()){
            assertThrows(OverlappingFileLockException.class,Database::new);
            assertFalse(Files.exists(dir));
            assertTrue(lock.isValid());
        }finally{
            System.clearProperty("billing.probe");
            System.clearProperty("billing.testId");
        }
    }
}
