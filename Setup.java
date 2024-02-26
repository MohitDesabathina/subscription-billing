import java.nio.file.*;
import java.security.MessageDigest;
import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

class Setup {
    static final Path root=Path.of(".runtime").toAbsolutePath().normalize();
    static final HttpClient http=HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(20)).build();
    static final String central="https://repo.maven.apache.org/maven2/";
    static void check(Path file,String hash) throws Exception {
        var digest=MessageDigest.getInstance("SHA-256");
        try(var in=Files.newInputStream(file)){
            in.transferTo(new java.security.DigestOutputStream(java.io.OutputStream.nullOutputStream(),digest));
        }
        if(!HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(hash))
            throw new SecurityException("Modified artifact "+file.getFileName());
    }
    static void fetch(String item,boolean offline) throws Exception {
        var fields=item.split(" ",2);
        String name=fields[1];
        var file=root.resolve(name).normalize();
        if(!file.startsWith(root)||!name.matches("[a-zA-Z0-9._/+~-]+"))throw new SecurityException();
        if(Files.exists(file)){check(file,fields[0]);return;}
        if(offline)throw new IllegalStateException("Missing artifact "+file.getFileName());
        String url=central+(name.equals("m.zip")?"org/apache/maven/apache-maven/3.9.11/apache-maven-3.9.11-bin.zip":name.substring(5));
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),"download",".part");
        var request=HttpRequest.newBuilder(URI.create(url)).timeout(java.time.Duration.ofMinutes(3)).build();
        int status=http.send(request,HttpResponse.BodyHandlers.ofFile(tmp)).statusCode();
        if(status!=200)throw new java.io.IOException(name+" HTTP "+status);
        check(tmp,fields[0]);
        Files.move(tmp,file);
    }
    public static void main(String[] args) throws Exception {
        if(!System.getProperty("java.version").equals("21.0.13.1"))throw new Error("Use Temurin 21.0.13.1+2");
        boolean offline=Arrays.asList(args).contains("offline");
        var list=Files.readAllLines(Path.of("artifacts.lock"));
        try(var pool=Executors.newFixedThreadPool(6)){
            var futures=new ArrayList<Future<Void>>();
            for(String item:list)futures.add(pool.submit(()->{fetch(item,offline);return null;}));
            for(var f:futures)f.get();
        }
        System.out.println("Verified "+list.size()+" SHA-256 entries");
        try(var zip=new ZipInputStream(Files.newInputStream(root.resolve("m.zip")))){
            for(ZipEntry entry;(entry=zip.getNextEntry())!=null;){
                Path file=root.resolve(entry.getName()).normalize();
                if(!file.startsWith(root.resolve("apache-maven-3.9.11")))throw new SecurityException();
                if(!entry.isDirectory()){
                    Files.createDirectories(file.getParent());
                    if(Files.exists(file)){
                        if(!Arrays.equals(Files.readAllBytes(file),zip.readAllBytes()))
                            throw new SecurityException("Modified Maven file "+file.getFileName());
                    }else Files.copy(zip,file);
                }
            }
        }
    }
}
